LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := sviewd
LOCAL_SRC_FILES := sviewd.c
LOCAL_CFLAGS := -Wall -Wextra -Werror
LOCAL_INIT_RC := sviewd.rc
include $(BUILD_EXECUTABLE)
