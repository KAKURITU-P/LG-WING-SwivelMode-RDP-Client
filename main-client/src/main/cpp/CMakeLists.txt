cmake_minimum_required(VERSION 3.22)
project(wingrdp LANGUAGES C)

# 事前ビルドした FreeRDP（install prefix）へのパスは Gradle から渡す
set(FREERDP_INSTALL_ROOT "" CACHE PATH "FreeRDP install root")

add_library(wingrdp SHARED wingrdp.c)

target_include_directories(wingrdp PRIVATE
    ${FREERDP_INSTALL_ROOT}/include
)

# 事前ビルドされた FreeRDP / WinPR をインポート
add_library(freerdp2 SHARED IMPORTED)
set_target_properties(freerdp2 PROPERTIES
    IMPORTED_LOCATION ${FREERDP_INSTALL_ROOT}/lib/libfreerdp2.so)

add_library(winpr2 SHARED IMPORTED)
set_target_properties(winpr2 PROPERTIES
    IMPORTED_LOCATION ${FREERDP_INSTALL_ROOT}/lib/libwinpr2.so)

target_link_libraries(wingrdp
    freerdp2
    winpr2
    android
    log
)
