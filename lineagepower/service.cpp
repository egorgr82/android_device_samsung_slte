/*
 * vendor.lineage.power@1.0::ILineagePower for slte.
 *
 * LineageOS asks this interface how many performance profiles the device
 * has (Settings > Battery > Performance profile) and then switches them with
 * POWER_HINT_SET_PROFILE through the regular power HAL, which power.c
 * (power.universal5430) already handles. Only getFeature is needed here.
 */
#define LOG_TAG "vendor.lineage.power@1.0-service.slte"

#include <hidl/HidlTransportSupport.h>
#include <log/log.h>
#include <vendor/lineage/power/1.0/ILineagePower.h>

using ::android::OK;
using ::android::sp;
using ::android::hardware::configureRpcThreadpool;
using ::android::hardware::joinRpcThreadpool;
using ::android::hardware::Return;
using ::vendor::lineage::power::V1_0::ILineagePower;
using ::vendor::lineage::power::V1_0::LineageFeature;

// power_save, balanced, high_performance (power.c)
static constexpr int32_t kNumProfiles = 3;

struct LineagePower : public ILineagePower {
    Return<int32_t> getFeature(LineageFeature feature) override {
        return feature == LineageFeature::SUPPORTED_PROFILES ? kNumProfiles : -1;
    }
};

int main() {
    configureRpcThreadpool(1, true /* callerWillJoin */);
    sp<ILineagePower> service = new LineagePower();
    if (service->registerAsService() != OK) {
        ALOGE("Could not register ILineagePower");
        return 1;
    }
    joinRpcThreadpool();
    return 1;
}
