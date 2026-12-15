# Device specific OTA additions for slte

def FullOTA_InstallEnd(info):
  PrepareRecoveryForGApps(info)


def IncrementalOTA_InstallEnd(info):
  PrepareRecoveryForGApps(info)


def PrepareRecoveryForGApps(info):
  # Some TWRP builds for this device (e.g. 3.7.0_9) ship toybox without the
  # /sbin/install link, and OpenGApps then aborts with "ERROR 10". Add the
  # link and the /tmp/bin directory OpenGApps expects. This only changes the
  # running recovery (its ramdisk), until it reboots, so GApps flashed right
  # after the ROM install without manual commands. Nothing is done where
  # install already exists.
  info.script.AppendExtra(
      'run_program("/sbin/sh", "-c", '
      '"if [ ! -e /sbin/install ] && [ -x /sbin/toybox ]; then '
      'ln -s toybox /sbin/install; fi; mkdir -p /tmp/bin");')
