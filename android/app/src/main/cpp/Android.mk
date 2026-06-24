LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := ncnn
LOCAL_SRC_FILES := ../jniLibs/$(TARGET_ARCH_ABI)/libncnn.so
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/ncnn/include
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := ncnn_bridge
LOCAL_SRC_FILES := ncnn_bridge.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/ncnn/include
LOCAL_SHARED_LIBRARIES := ncnn
LOCAL_LDLIBS := -llog -landroid -lvulkan
include $(BUILD_SHARED_LIBRARY)
