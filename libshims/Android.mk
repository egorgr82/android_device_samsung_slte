# Copyright (C) 2016 The CyanogenMod Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)

LOCAL_SHARED_LIBRARIES := libgui liblog libutils
LOCAL_SRC_FILES := libshim.cpp
LOCAL_MODULE := libshim
LOCAL_MODULE_TAGS := optional
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)

LOCAL_SRC_FILES := k3gshim.c
LOCAL_MODULE := libk3gshim
LOCAL_MODULE_TAGS := optional
LOCAL_CFLAGS := -Wall -Werror
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)

LOCAL_SRC_FILES := k3gril_preload.c
LOCAL_SHARED_LIBRARIES := libdl
LOCAL_MODULE := libk3gril_preload
LOCAL_MODULE_TAGS := optional
LOCAL_CFLAGS := -Wall -Werror
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)

LOCAL_SRC_FILES := k3gcamera_shim.cpp
LOCAL_MODULE := libk3gcamera_shim
LOCAL_MODULE_TAGS := optional
LOCAL_CFLAGS := -Wall -Werror
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)

LOCAL_SRC_FILES := k3ggps_shim.cpp
LOCAL_SHARED_LIBRARIES := libsensor libutils liblog libdl
LOCAL_MODULE := libk3ggps_shim
LOCAL_MODULE_TAGS := optional
LOCAL_CFLAGS := -Wall -Werror
include $(BUILD_SHARED_LIBRARY)
