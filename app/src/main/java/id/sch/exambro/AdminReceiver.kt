package id.sch.exambro

import android.app.admin.DeviceAdminReceiver

/**
 * Receiver untuk mode Device Owner (kunci penuh).
 * Aktifkan lewat adb pada HP yang baru/reset:
 *   adb shell dpm set-device-owner id.sch.exambro/.AdminReceiver
 */
class AdminReceiver : DeviceAdminReceiver()
