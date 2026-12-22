/*
 * Symbols that the Android 6 camera blob libexynoscamera.so expects from
 * the Samsung framework. Loaded into it only, through TARGET_LD_SHIM_LIBS.
 */
#include <unistd.h>

namespace android {

/*
 * Samsung additions to CameraParameters. The HAL both writes and reads these
 * keys, so only consistency with itself matters.
 */
class CameraParameters {
public:
    static const char KEY_RT_HDR[];
    static const char KEY_SUPPORTED_RT_HDR[];
    static const char KEY_PHASE_AF[];
    static const char KEY_SUPPORTED_PHASE_AF[];
    static const char KEY_DYNAMIC_RANGE_CONTROL[];
    static const char KEY_SUPPORTED_METERING_MODE[];
    static const char METERING_CENTER[];
    static const char METERING_MATRIX[];
    static const char METERING_SPOT[];
    static const char EFFECT_POINT_BLUE[];
    static const char PIXEL_FORMAT_YUV420SP_NV21[];
    static const char ISO_AUTO[];
    static const char ISO_100[];
    static const char ISO_200[];
    static const char ISO_400[];
    static const char ISO_800[];
};

const char CameraParameters::KEY_RT_HDR[] = "rt-hdr";
const char CameraParameters::KEY_SUPPORTED_RT_HDR[] = "rt-hdr-values";
const char CameraParameters::KEY_PHASE_AF[] = "phase-af";
const char CameraParameters::KEY_SUPPORTED_PHASE_AF[] = "phase-af-values";
const char CameraParameters::KEY_DYNAMIC_RANGE_CONTROL[] = "dynamic-range-control";
const char CameraParameters::KEY_SUPPORTED_METERING_MODE[] = "metering-values";
const char CameraParameters::METERING_CENTER[] = "center";
const char CameraParameters::METERING_MATRIX[] = "matrix";
const char CameraParameters::METERING_SPOT[] = "spot";
const char CameraParameters::EFFECT_POINT_BLUE[] = "point-blue";
const char CameraParameters::PIXEL_FORMAT_YUV420SP_NV21[] = "nv21";
const char CameraParameters::ISO_AUTO[] = "auto";
const char CameraParameters::ISO_100[] = "100";
const char CameraParameters::ISO_200[] = "200";
const char CameraParameters::ISO_400[] = "400";
const char CameraParameters::ISO_800[] = "800";

} // namespace android

/*
 * android::Fence::~Fence(). Pie only has it inline. The blob constructs Fence
 * objects with the Android 6 layout: LightRefBase's 32-bit count, then the fd.
 */
extern "C" void _ZN7android5FenceD1Ev(void *self)
{
    int fd = reinterpret_cast<int *>(self)[1];
    if (fd >= 0)
        close(fd);
}

#include <stdint.h>
extern "C" int32_t android_atomic_dec(volatile int32_t* addr) {
    return __sync_fetch_and_sub(addr, 1);
}

#include <dlfcn.h>
extern "C" int _ZN7android5Fence4waitEj(void* thiz, unsigned int timeout) {
    typedef int (*wait_fn)(void*, int);
    static wait_fn real = (wait_fn)dlsym(RTLD_DEFAULT, "_ZN7android5Fence4waitEi");
    return real ? real(thiz, (int)timeout) : -22;
}

extern "C" int _ZN7android19GraphicBufferMapper4lockEPK13native_handleiRKNS_4RectEPPv(void* thiz, const void* handle, int usage, const void* rect, void** vaddr) {
    typedef int (*lock_fn)(void*, const void*, unsigned int, const void*, void**);
    static lock_fn real = (lock_fn)dlsym(RTLD_DEFAULT, "_ZN7android19GraphicBufferMapper4lockEPK13native_handlejRKNS_4RectEPPv");
    return real ? real(thiz, handle, (unsigned int)usage, rect, vaddr) : -22;
}

#include <stddef.h>

/*
 * libvdis.so (video stabilization) calls ASensorManager from libandroid.so,
 * which inside android.hardware.camera.provider@2.4-service connects to
 * /dev/vndbinder and hangs forever waiting for sensorservice.
 */
extern "C" void *ASensorManager_getInstance(void) {
    return reinterpret_cast<void *>(1);
}

extern "C" void *ASensorManager_getDefaultSensor(void * /* manager */, int /* type */) {
    return nullptr;
}

extern "C" void *ASensorManager_createEventQueue(void * /* manager */, void * /* looper */,
                                                 int /* ident */, void * /* callback */,
                                                 void * /* data */) {
    return nullptr;
}

extern "C" int ASensorManager_destroyEventQueue(void * /* manager */, void * /* queue */) {
    return 0;
}

extern "C" int ASensorEventQueue_enableSensor(void * /* queue */, void * /* sensor */) {
    return -1;
}

extern "C" int ASensorEventQueue_setEventRate(void * /* queue */, void * /* sensor */,
                                              int32_t /* usec */) {
    return -1;
}

extern "C" ssize_t ASensorEventQueue_getEvents(void * /* queue */, void * /* events */,
                                               size_t /* count */) {
    return 0;
}
