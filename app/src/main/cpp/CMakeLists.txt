cmake_minimum_required(VERSION 3.22.1)
project(nullstrap_discord LANGUAGES CXX)

find_package(discord_partner_sdk REQUIRED CONFIG)
add_library(nullstrap_discord SHARED discord_bridge.cpp)
target_compile_features(nullstrap_discord PRIVATE cxx_std_20)
target_link_options(nullstrap_discord PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
)
target_link_libraries(nullstrap_discord PRIVATE discord_partner_sdk::discord_partner_sdk log)
