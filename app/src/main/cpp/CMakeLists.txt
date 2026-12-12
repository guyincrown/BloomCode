cmake_minimum_required(VERSION 3.22.1)
project(bloomcode_native LANGUAGES CXX)

# ---- Discord Social SDK bridge ------------------------------------------------------------------------------------
# DISCORD_SDK_DIR is the extracted AAR (see extractDiscordSdk in app/build.gradle.kts).
set(DISCORD_INC ${DISCORD_SDK_DIR}/prefab/modules/discord_partner_sdk/include)
set(DISCORD_LIB ${DISCORD_SDK_DIR}/jni/${ANDROID_ABI}/libdiscord_partner_sdk.so)
if(NOT EXISTS ${DISCORD_LIB})
    message(FATAL_ERROR "Discord SDK library not found for ${ANDROID_ABI}: ${DISCORD_LIB}")
endif()
add_library(discord_partner_sdk SHARED IMPORTED)
set_target_properties(discord_partner_sdk PROPERTIES IMPORTED_LOCATION ${DISCORD_LIB})

add_library(bloom_discord SHARED discord_bridge.cpp)
target_compile_features(bloom_discord PRIVATE cxx_std_17)
target_include_directories(bloom_discord PRIVATE ${DISCORD_INC})
target_link_libraries(bloom_discord PRIVATE discord_partner_sdk android log)

# ---- Node.js bridge ---------------------------------------------------------------------------------------------
# libnode.so comes from nodejs-mobile; scripts/fetch-node-runtime.sh places it in app/src/main/jniLibs/<abi>/.
# When it is missing the bridge still builds, and the app reports that the Node runtime is not bundled.
set(NODE_LIB ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libnode.so)
add_library(bloom_node SHARED node_bridge.cpp)
target_compile_features(bloom_node PRIVATE cxx_std_17)
if(EXISTS ${NODE_LIB})
    add_library(node SHARED IMPORTED)
    set_target_properties(node PROPERTIES IMPORTED_LOCATION ${NODE_LIB})
    target_compile_definitions(bloom_node PRIVATE BLOOM_HAS_NODE=1)
    target_link_libraries(bloom_node PRIVATE node android log)
else()
    message(WARNING "libnode.so missing for ${ANDROID_ABI}: building without the Node runtime")
    target_link_libraries(bloom_node PRIVATE android log)
endif()
