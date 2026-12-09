#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <errno.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <linux/usbdevice_fs.h>
#include <android/log.h>

#define LOG_TAG "UacNativeAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define NUM_URBS 8
#define PACKETS_PER_URB 16
#define PCM_RING_CAPACITY 65536

typedef struct {
    int fd;
    int interface_num;
    int endpoint_addr;
    int max_packet_size;
    int active;
    int stop_requested;
    struct usbdevfs_urb *urbs[NUM_URBS];
    uint8_t *urb_buffers[NUM_URBS];
    int urb_submitted[NUM_URBS];
    uint8_t ring[PCM_RING_CAPACITY];
    int ring_head;
    int ring_tail;
    int ring_count;
} UacStreamContext;

static void ring_push(UacStreamContext *ctx, const uint8_t *data, int len) {
    for (int i = 0; i < len; i++) {
        if (ctx->ring_count >= PCM_RING_CAPACITY) {
            ctx->ring_tail = (ctx->ring_tail + 1) % PCM_RING_CAPACITY;
            ctx->ring_count--;
        }
        ctx->ring[ctx->ring_head] = data[i];
        ctx->ring_head = (ctx->ring_head + 1) % PCM_RING_CAPACITY;
        ctx->ring_count++;
    }
}

static int ring_pop(UacStreamContext *ctx, uint8_t *out, int max_len) {
    int to_copy = ctx->ring_count < max_len ? ctx->ring_count : max_len;
    for (int i = 0; i < to_copy; i++) {
        out[i] = ctx->ring[ctx->ring_tail];
        ctx->ring_tail = (ctx->ring_tail + 1) % PCM_RING_CAPACITY;
    }
    ctx->ring_count -= to_copy;
    return to_copy;
}

static int find_urb_index(UacStreamContext *ctx, struct usbdevfs_urb *urb) {
    for (int i = 0; i < NUM_URBS; i++) {
        if (ctx->urbs[i] == urb) return i;
    }
    return -1;
}

static void prepare_and_submit_urb(UacStreamContext *ctx, int idx) {
    struct usbdevfs_urb *urb = ctx->urbs[idx];
    if (!urb || ctx->stop_requested) return;
    memset(urb, 0, sizeof(struct usbdevfs_urb) + PACKETS_PER_URB * sizeof(struct usbdevfs_iso_packet_desc));
    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint = (unsigned char)(ctx->endpoint_addr & 0xFF);
    urb->flags = USBDEVFS_URB_ISO_ASAP;
    urb->buffer = ctx->urb_buffers[idx];
    urb->buffer_length = PACKETS_PER_URB * ctx->max_packet_size;
    urb->number_of_packets = PACKETS_PER_URB;
    for (int p = 0; p < PACKETS_PER_URB; p++) {
        urb->iso_frame_desc[p].length = (unsigned int)ctx->max_packet_size;
    }
    int rc = ioctl(ctx->fd, USBDEVFS_SUBMITURB, urb);
    if (rc == 0) {
        ctx->urb_submitted[idx] = 1;
    } else {
        ctx->urb_submitted[idx] = 0;
        LOGW("USBDEVFS_SUBMITURB failed idx=%d errno=%d", idx, errno);
    }
}

JNIEXPORT jlong JNICALL
Java_com_example_audio_UacNativeBridge_nativeOpenStream(
        JNIEnv *env,
        jobject thiz,
        jint fd,
        jint interface_num,
        jint alt_setting,
        jint endpoint_addr,
        jint max_packet_size) {
    (void)env;
    (void)thiz;

    if (fd < 0 || max_packet_size <= 0 || max_packet_size > 4096) {
        LOGE("Invalid open args fd=%d maxPkt=%d", fd, max_packet_size);
        return 0;
    }

    // Detach kernel snd-usb-audio from this streaming interface if currently bound
    struct usbdevfs_ioctl disconnect_cmd;
    memset(&disconnect_cmd, 0, sizeof(disconnect_cmd));
    disconnect_cmd.ifno = interface_num;
    disconnect_cmd.ioctl_code = USBDEVFS_DISCONNECT;
    disconnect_cmd.data = NULL;
    if (ioctl(fd, USBDEVFS_IOCTL, &disconnect_cmd) < 0 && errno != ENODATA) {
        LOGW("USBDEVFS_DISCONNECT if=%d errno=%d", interface_num, errno);
    }

    int iface = interface_num;
    if (ioctl(fd, USBDEVFS_CLAIMINTERFACE, &iface) < 0) {
        LOGE("USBDEVFS_CLAIMINTERFACE if=%d failed errno=%d", interface_num, errno);
        return 0;
    }

    struct usbdevfs_setinterface set_if;
    set_if.interface = (unsigned int)interface_num;
    set_if.altsetting = (unsigned int)alt_setting;
    if (ioctl(fd, USBDEVFS_SETINTERFACE, &set_if) < 0) {
        LOGE("USBDEVFS_SETINTERFACE if=%d alt=%d failed errno=%d", interface_num, alt_setting, errno);
        ioctl(fd, USBDEVFS_RELEASEINTERFACE, &iface);
        return 0;
    }

    UacStreamContext *ctx = (UacStreamContext *)calloc(1, sizeof(UacStreamContext));
    if (!ctx) {
        ioctl(fd, USBDEVFS_RELEASEINTERFACE, &iface);
        return 0;
    }
    ctx->fd = fd;
    ctx->interface_num = interface_num;
    ctx->endpoint_addr = endpoint_addr;
    ctx->max_packet_size = max_packet_size;
    ctx->active = 1;

    size_t urb_size = sizeof(struct usbdevfs_urb) + PACKETS_PER_URB * sizeof(struct usbdevfs_iso_packet_desc);
    int submitted_count = 0;
    for (int i = 0; i < NUM_URBS; i++) {
        ctx->urbs[i] = (struct usbdevfs_urb *)calloc(1, urb_size);
        ctx->urb_buffers[i] = (uint8_t *)calloc((size_t)PACKETS_PER_URB, (size_t)max_packet_size);
        if (!ctx->urbs[i] || !ctx->urb_buffers[i]) {
            LOGE("Out of memory allocating URB %d", i);
            ctx->stop_requested = 1;
            break;
        }
        prepare_and_submit_urb(ctx, i);
        if (ctx->urb_submitted[i]) submitted_count++;
    }

    if (submitted_count == 0) {
        LOGE("Failed to submit any isochronous URBs");
        for (int i = 0; i < NUM_URBS; i++) {
            free(ctx->urbs[i]);
            free(ctx->urb_buffers[i]);
        }
        free(ctx);
        ioctl(fd, USBDEVFS_RELEASEINTERFACE, &iface);
        return 0;
    }

    LOGI("UAC native stream opened: fd=%d if=%d alt=%d ep=0x%02x maxPkt=%d urbs=%d",
         fd, interface_num, alt_setting, endpoint_addr & 0xFF, max_packet_size, submitted_count);
    return (jlong)(intptr_t)ctx;
}

JNIEXPORT jint JNICALL
Java_com_example_audio_UacNativeBridge_nativeReadPcm(
        JNIEnv *env,
        jobject thiz,
        jlong handle,
        jbyteArray out_array,
        jint max_bytes) {
    (void)thiz;
    UacStreamContext *ctx = (UacStreamContext *)(intptr_t)handle;
    if (!ctx || !ctx->active || ctx->stop_requested || max_bytes <= 0) {
        return -1;
    }

    uint8_t local_buf[16384];
    int capped = max_bytes < (int)sizeof(local_buf) ? max_bytes : (int)sizeof(local_buf);

    if (ctx->ring_count >= capped) {
        int n = ring_pop(ctx, local_buf, capped);
        (*env)->SetByteArrayRegion(env, out_array, 0, n, (const jbyte *)local_buf);
        return n;
    }

    struct pollfd pfd;
    pfd.fd = ctx->fd;
    pfd.events = POLLOUT;
    pfd.revents = 0;

    int prc = poll(&pfd, 1, 100);
    if (prc < 0) {
        if (errno == EINTR) return 0;
        return -1;
    }
    if (pfd.revents & (POLLERR | POLLHUP | POLLNVAL)) {
        return -19; // ENODEV / disconnected
    }

    while (!ctx->stop_requested) {
        struct usbdevfs_urb *reaped = NULL;
        int rrc = ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &reaped);
        if (rrc < 0) {
            if (errno == EAGAIN) break;
            if (errno == ENODEV) return -19;
            break;
        }
        if (!reaped) break;

        int idx = find_urb_index(ctx, reaped);
        if (idx >= 0) {
            ctx->urb_submitted[idx] = 0;
        }

        if (reaped->status == 0 || reaped->actual_length > 0) {
            uint8_t *base = (uint8_t *)reaped->buffer;
            int offset = 0;
            for (int p = 0; p < reaped->number_of_packets; p++) {
                int pkt_len = (int)reaped->iso_frame_desc[p].actual_length;
                int pkt_status = reaped->iso_frame_desc[p].status;
                if (pkt_status == 0 && pkt_len > 0 && offset + pkt_len <= reaped->buffer_length) {
                    ring_push(ctx, base + offset, pkt_len);
                }
                offset += ctx->max_packet_size;
            }
        }

        if (idx >= 0 && !ctx->stop_requested) {
            prepare_and_submit_urb(ctx, idx);
        }
    }

    int read_bytes = ring_pop(ctx, local_buf, capped);
    if (read_bytes > 0) {
        (*env)->SetByteArrayRegion(env, out_array, 0, read_bytes, (const jbyte *)local_buf);
    }
    return read_bytes;
}

JNIEXPORT void JNICALL
Java_com_example_audio_UacNativeBridge_nativeCloseStream(
        JNIEnv *env,
        jobject thiz,
        jlong handle) {
    (void)env;
    (void)thiz;
    UacStreamContext *ctx = (UacStreamContext *)(intptr_t)handle;
    if (!ctx) return;

    ctx->stop_requested = 1;
    ctx->active = 0;

    for (int i = 0; i < NUM_URBS; i++) {
        if (ctx->urb_submitted[i] && ctx->urbs[i]) {
            ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->urbs[i]);
        }
    }

    // Drain any discarded URBs
    for (int tries = 0; tries < NUM_URBS * 2; tries++) {
        struct usbdevfs_urb *reaped = NULL;
        if (ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &reaped) < 0) {
            break;
        }
    }

    struct usbdevfs_setinterface reset_if;
    reset_if.interface = (unsigned int)ctx->interface_num;
    reset_if.altsetting = 0;
    ioctl(ctx->fd, USBDEVFS_SETINTERFACE, &reset_if);

    int iface = ctx->interface_num;
    ioctl(ctx->fd, USBDEVFS_RELEASEINTERFACE, &iface);

    // Re-attach kernel snd-usb-audio driver cleanly
    struct usbdevfs_ioctl connect_cmd;
    memset(&connect_cmd, 0, sizeof(connect_cmd));
    connect_cmd.ifno = ctx->interface_num;
    connect_cmd.ioctl_code = USBDEVFS_CONNECT;
    connect_cmd.data = NULL;
    ioctl(ctx->fd, USBDEVFS_IOCTL, &connect_cmd);

    for (int i = 0; i < NUM_URBS; i++) {
        free(ctx->urbs[i]);
        free(ctx->urb_buffers[i]);
    }
    free(ctx);
    LOGI("UAC native stream closed");
}
