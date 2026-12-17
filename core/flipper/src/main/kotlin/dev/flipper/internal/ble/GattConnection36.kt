package dev.flipper.internal.ble

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.content.Context
import android.os.Handler
import androidx.annotation.RequiresPermission

/** FlipperZeroKit's legacy LE connection path for the host's compileSdk 36. */
@RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
internal fun BluetoothDevice.connectGattCompat(
    context: Context,
    callback: BluetoothGattCallback,
    handler: Handler,
    autoConnect: Boolean,
): BluetoothGatt? = connectGatt(
    context, autoConnect, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler
)
