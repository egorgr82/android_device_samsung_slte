/*
 * gpsd (Android 5 blob) uses android::Singleton<SensorManager> from libgui.
 * On Pie SensorManager lives in libsensor, is not a Singleton and has a
 * different layout. The blob inlines Singleton::getInstance():
 *   lock sLock; if (!sInstance) { sInstance = new SensorManager(); }
 * and then calls methods on that object (sized for Lollipop).
 *
 * We provide the Singleton statics, a SensorManager() constructor that only
 * stores a pointer to the real Pie instance in the blob's storage, and
 * forward the calls to libsensor through dlsym so that none of these
 * definitions can resolve to themselves.
 */

#include <dlfcn.h>
#include <stddef.h>
#include <sys/types.h>

#include <log/log.h>
#include <sensor/SensorManager.h>
#include <utils/Mutex.h>
#include <utils/Singleton.h>
#include <utils/String16.h>
#include <utils/String8.h>

using android::Sensor;
using android::SensorManager;
using android::String16;
using android::String8;

namespace android {
template <> Mutex Singleton<SensorManager>::sLock(Mutex::PRIVATE);
template <> SensorManager *Singleton<SensorManager>::sInstance(nullptr);
}  // namespace android

namespace {

void *libsensor() {
    static void *handle = dlopen("libsensor.so", RTLD_NOW);
    if (handle == nullptr) {
        ALOGE("k3ggps_shim: dlopen libsensor.so: %s", dlerror());
    }
    return handle;
}

template <typename T>
T real(const char *name) {
    void *handle = libsensor();
    void *sym = handle == nullptr ? nullptr : dlsym(handle, name);
    if (sym == nullptr) {
        ALOGE("k3ggps_shim: missing %s", name);
    }
    return reinterpret_cast<T>(sym);
}

SensorManager *manager(void *self) {
    return *static_cast<SensorManager **>(self);
}

}  // namespace

extern "C" {

// android::SensorManager::SensorManager()
void _ZN7android13SensorManagerC1Ev(void *self) {
    *static_cast<SensorManager **>(self) =
            &SensorManager::getInstanceForPackage(String16("gpsd"));
}

// android::SensorManager::getSensorList(android::Sensor const* const**) const
ssize_t _ZNK7android13SensorManager13getSensorListEPPKPKNS_6SensorE(void *self,
        Sensor const *const **list) {
    using Fn = ssize_t (*)(SensorManager *, Sensor const *const **);
    static Fn fn = real<Fn>("_ZN7android13SensorManager13getSensorListEPPKPKNS_6SensorE");
    return fn ? fn(manager(self), list) : 0;
}

// android::SensorManager::getDefaultSensor(int)
Sensor const *_ZN7android13SensorManager16getDefaultSensorEi(void *self, int type) {
    using Fn = Sensor const *(*)(SensorManager *, int);
    static Fn fn = real<Fn>("_ZN7android13SensorManager16getDefaultSensorEi");
    return fn ? fn(manager(self), type) : nullptr;
}

// android::SensorManager::createEventQueue()
// ARM EABI: sp<> result by hidden pointer in r0, this in r1.
// Pie version takes (String8 packageName, int mode); String8 goes by reference.
void _ZN7android13SensorManager16createEventQueueEv(void *result, void *self) {
    using Fn = void (*)(void *, SensorManager *, String8 *, int);
    static Fn fn = real<Fn>("_ZN7android13SensorManager16createEventQueueENS_7String8Ei");
    if (fn) {
        String8 pkg("gpsd");
        fn(result, manager(self), &pkg, 0);
    } else {
        *static_cast<void **>(result) = nullptr;
    }
}

}  // extern "C"

#include <stdlib.h>

extern "C" {

// OpenSSL symbol missing in BoringSSL
void *CRYPTO_malloc(int num, const char * /* file */, int /* line */) {
    return num > 0 ? malloc(num) : nullptr;
}

// OpenSSL macros (set_options, set_mode, ...) end up here; flag values differ
// in BoringSSL, so ignore them. TLS is only needed for SUPL, not for a GPS fix.
long SSL_CTX_ctrl(void * /* ctx */, int /* cmd */, long /* larg */, void * /* parg */) {
    return 0;
}

}  // extern "C"
