# Open-source swipe engine, a copy of OpenSwipe's engine (MIT, see LICENSE and README.md). arm64 only.
LOCAL_PATH := $(call my-dir)

ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
include $(CLEAR_VARS)
LOCAL_MODULE := libjni_swipe
LOCAL_SRC_FILES := jni_swipe.cpp src/swipe_layout.cpp src/swipe_net.cpp src/swipe_beam.cpp src/swipe_geo.cpp src/swipe_engine.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include
LOCAL_CPPFLAGS := -std=c++20 -O3 -flto -fvisibility=hidden -fvisibility-inlines-hidden -ffunction-sections -fdata-sections
LOCAL_LDFLAGS := -flto -Wl,-z,max-page-size=16384 -Wl,--gc-sections -Wl,--build-id=none -Wl,--exclude-libs,ALL
include $(BUILD_SHARED_LIBRARY)
endif
