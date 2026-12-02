cmake_minimum_required(VERSION 3.22.1)
project(layerkeys)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(layerkeys SHARED engine.cpp)

target_compile_options(layerkeys PRIVATE -O3 -Wall -Wno-unused-function -Wno-unused-variable)
target_link_libraries(layerkeys oboe::oboe log android)
