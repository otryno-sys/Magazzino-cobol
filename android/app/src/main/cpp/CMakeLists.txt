cmake_minimum_required(VERSION 3.22.1)
project(magjrn_engine C)

set(REPO_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../..")
set(GEN_DIR "${CMAKE_CURRENT_SOURCE_DIR}/generated")
set(DEPS_DIR "${REPO_ROOT}/android/native-deps/${ANDROID_ABI}")

if(NOT EXISTS "${DEPS_DIR}/lib/libcob.a")
    message(FATAL_ERROR "Missing static libcob.a at ${DEPS_DIR}/lib/libcob.a. Run scripts/build_android_deps.sh first.")
endif()
if(NOT EXISTS "${GEN_DIR}/MAGJRN.c")
    message(FATAL_ERROR "Missing generated COBOL C sources at ${GEN_DIR}. Run scripts/build_android_native.sh first.")
endif()

add_library(magjrn_engine SHARED
    magjrn_jni.c
    "${GEN_DIR}/MAGJRN.c"
    "${GEN_DIR}/MAGTIME.c"
    "${GEN_DIR}/MAGCHK.c"
    "${REPO_ROOT}/src/mag_posix.c"
)

target_include_directories(magjrn_engine PRIVATE
    "${DEPS_DIR}/include"
    "${GEN_DIR}"
)

set_source_files_properties(
    magjrn_jni.c
    "${REPO_ROOT}/src/mag_posix.c"
    PROPERTIES COMPILE_OPTIONS "-std=c11;-O2;-Wall;-Wextra;-Werror;-fPIC"
)

set_source_files_properties(
    "${GEN_DIR}/MAGJRN.c"
    "${GEN_DIR}/MAGTIME.c"
    "${GEN_DIR}/MAGCHK.c"
    PROPERTIES COMPILE_OPTIONS "-O2;-fPIC;-fsigned-char;-Wno-unused;-Wno-pointer-sign"
)

target_link_libraries(magjrn_engine
    "${DEPS_DIR}/lib/libcob.a"
    "${DEPS_DIR}/lib/libgmp.a"
    m
    dl
    log
)

target_link_options(magjrn_engine PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,--no-undefined"
)
