cmake_minimum_required(VERSION 3.22.1)
project(gentv_core LANGUAGES CXX)

add_library(gentv_core SHARED native_core.cpp)
target_compile_features(gentv_core PRIVATE cxx_std_17)
target_compile_options(gentv_core PRIVATE -Wall -Wextra -Werror)
find_library(log-lib log)

# If scripts/build-rust-android.sh has produced the static archive, JNI delegates to Rust.
# The C++ implementation remains a deterministic fallback for environments without Rust.
set(RUST_ARCHIVE "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libgentv_core.a")
if(EXISTS "${RUST_ARCHIVE}")
    add_library(gentv_rust STATIC IMPORTED)
    set_target_properties(gentv_rust PROPERTIES IMPORTED_LOCATION "${RUST_ARCHIVE}")
    target_compile_definitions(gentv_core PRIVATE GENTV_HAS_RUST=1)
    target_link_libraries(gentv_core PRIVATE gentv_rust dl m)
endif()

target_link_libraries(gentv_core PRIVATE ${log-lib})
