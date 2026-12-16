cmake_minimum_required(VERSION 3.10)
project(asteroid-phonelink CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)

find_package(AsteroidApp REQUIRED)

add_executable(asteroid-phonelink src/main.cpp src/resources.qrc)
target_link_libraries(asteroid-phonelink PRIVATE AsteroidApp)
