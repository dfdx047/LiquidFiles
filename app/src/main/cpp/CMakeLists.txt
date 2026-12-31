# SPDX-License-Identifier: MIT
# Copyright (c) 2026 DFD (dfdx047)

cmake_minimum_required(VERSION 3.22.1)
project(liquidfiles_archive LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(LIBDEFLATE_BUILD_STATIC_LIB ON CACHE BOOL "" FORCE)
set(LIBDEFLATE_BUILD_SHARED_LIB OFF CACHE BOOL "" FORCE)
set(LIBDEFLATE_BUILD_GZIP OFF CACHE BOOL "" FORCE)
set(LIBDEFLATE_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LIBDEFLATE_USE_SHARED_LIB OFF CACHE BOOL "" FORCE)
set(LIBDEFLATE_INSTALL OFF CACHE BOOL "" FORCE)

add_subdirectory(third_party/libdeflate)

add_library(liquidfiles_archive SHARED
    zip_core.cpp
    liquidfiles_archive.cpp
)

target_include_directories(liquidfiles_archive PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party/libdeflate
)

target_compile_options(liquidfiles_archive PRIVATE
    -O3
    -fvisibility=hidden
    -Wall
    -Wextra
    -Wno-unused-parameter
)

target_link_options(liquidfiles_archive PRIVATE
    -Wl,-z,max-page-size=16384
)

target_link_libraries(liquidfiles_archive PRIVATE
    libdeflate_static
    z
    log
)
