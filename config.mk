# SPDX-License-Identifier: Apache-2.0

PRODUCT_PACKAGES += \
    DtsSound \
    libdtsaudio \
    libdts-eagle-shared \
    libdtsdsec

ifneq ($(DTS_MODEL),)
PRODUCT_VENDOR_PROPERTIES += ro.vendor.dts.model=$(DTS_MODEL)
endif
