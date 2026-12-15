# Inherit from those products. Most specific first.
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony.mk)

# Inherit device configuration
$(call inherit-product, device/samsung/slte/device.mk)

# Inherit some common Lineage stuff.
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

# Inherit more LineageOS stuff.
$(call inherit-product, vendor/lineage/config/telephony.mk)

## Device identifier. This must come after all inclusions
PRODUCT_NAME := lineage_slte
PRODUCT_DEVICE := slte
PRODUCT_BRAND := samsung
PRODUCT_MANUFACTURER := samsung
PRODUCT_MODEL:= SM-G850F
PRODUCT_GMS_CLIENTID_BASE := android-samsung

PRODUCT_BUILD_PROP_OVERRIDES += \
    PRODUCT_MODEL=SM-G850F \
    PRODUCT_NAME=slte \
    PRODUCT_DEVICE=slte \
    TARGET_DEVICE=slte
