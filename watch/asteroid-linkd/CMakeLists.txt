cmake_minimum_required(VERSION 3.10)
project(asteroid-linkd CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_AUTOMOC ON)

find_package(Qt5 REQUIRED COMPONENTS Core DBus Network)

add_executable(asteroid-linkd main.cpp)
target_link_libraries(asteroid-linkd PRIVATE Qt5::Core Qt5::DBus Qt5::Network)
