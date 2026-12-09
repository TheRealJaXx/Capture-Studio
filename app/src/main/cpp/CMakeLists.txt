cmake_minimum_required(VERSION 3.22.1)
project(capture_uac_audio C)

add_library(capture_uac_audio SHARED
    uac_audio.c
)

find_library(log-lib log)

target_link_libraries(capture_uac_audio
    ${log-lib}
)
