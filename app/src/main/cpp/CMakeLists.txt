cmake_minimum_required(VERSION 3.18.1)
project("hevjni")

add_library(hevjni SHARED hev_jni.c)
find_library(log-lib log)
target_link_libraries(hevjni ${log-lib} dl)
