package com.kbs.words.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.IOException
import java.util.UUID

/** Un téléphone déjà associé dans les réglages Bluetooth. */
data class Peer(val address: String, val name: String, val phone: Boolean)

/**
 * Bluetooth classique entre des téléphones déjà associés (l'hôte en accepte jusqu'à trois). L'application ne cherche pas les appareils
 * alentour : elle n'a donc besoin ni de la localisation ni d'Internet.
 */
@SuppressLint("MissingPermission")
class BluetoothPort(private val context: Context) {
    private val adapter: BluetoothAdapter?
        get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    val available: Boolean get() = adapter != null

    /** Android 12 et plus demande l'accord de la personne. */
    val permission: String? = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else null

    val allowed: Boolean
        get() = permission.let { it == null || context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    val enabled: Boolean
        get() = try {
            adapter?.isEnabled == true
        } catch (e: SecurityException) {
            false
        }

    val myName: String
        get() = try {
            adapter?.name.orEmpty()
        } catch (e: SecurityException) {
            ""
        }

    /** Les téléphones d'abord : les casques et les montres sont aussi dans cette liste. */
    fun paired(): List<Peer> = try {
        adapter?.bondedDevices.orEmpty().map {
            Peer(it.address, it.name ?: it.address, it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE)
        }.sortedWith(compareByDescending<Peer> { it.phone }.thenBy { it.name.lowercase() })
    } catch (e: SecurityException) {
        emptyList()
    }

    fun listen(): BluetoothServerSocket =
        (adapter ?: throw IOException("Pas de Bluetooth")).listenUsingRfcommWithServiceRecord("KBS Words", SERVICE)

    fun socketTo(address: String): BluetoothSocket =
        (adapter ?: throw IOException("Pas de Bluetooth")).getRemoteDevice(address).createRfcommSocketToServiceRecord(SERVICE)

    private companion object {
        /** Identifiant propre à KBS WORDS : seules deux copies de ce jeu se reconnaissent (pas celles des dames). */
        val SERVICE: UUID = UUID.fromString("2b6c1f58-7d34-4e0a-b1c9-5a3e8f7d2c61")
    }
}
