package com.kbs.dames.net

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Une liaison Bluetooth classique (RFCOMM) entre deux téléphones déjà associés : des messages texte
 * dans les deux sens. Un objet sert à une seule connexion. L'autorisation est vérifiée par l'écran
 * avant tout appel.
 */
@SuppressLint("MissingPermission")
class BluetoothLink(private val scope: CoroutineScope, private val events: Events) {
    /** Appelés sur le fil d'affichage, jamais après [close]. */
    interface Events {
        fun connected(link: BluetoothLink)
        fun received(link: BluetoothLink, text: String)
        /** [wasConnected] distingue une coupure d'un échec de connexion. */
        fun lost(link: BluetoothLink, wasConnected: Boolean)
    }

    @Volatile private var server: BluetoothServerSocket? = null
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var closed = false
    private val outbox = Channel<String>(Channel.UNLIMITED)

    /** Attend qu'un adversaire se connecte. */
    fun host(adapter: BluetoothAdapter) = open {
        val listening = adapter.listenUsingRfcommWithServiceRecord(SERVICE, ID)
        server = listening
        if (closed) listening.close()
        val accepted = listening.accept()
        listening.close()
        accepted
    }

    /** Se connecte au téléphone qui a créé la partie. */
    fun join(device: BluetoothDevice) = open {
        val s = device.createRfcommSocketToServiceRecord(ID)
        socket = s
        s.connect()
        s
    }

    private fun open(connect: () -> BluetoothSocket) {
        scope.launch(Dispatchers.IO) {
            var connected = false
            try {
                val s = connect()
                socket = s
                if (closed) return@launch
                val input = DataInputStream(BufferedInputStream(s.inputStream))
                val output = DataOutputStream(BufferedOutputStream(s.outputStream))
                val writer = launch {
                    try {
                        for (text in outbox) {
                            output.writeUTF(text)
                            output.flush()
                        }
                        // Fermeture demandée : laisse au dernier message le temps de partir.
                        delay(300)
                    } catch (e: IOException) {
                        // La lecture signalera la coupure.
                    }
                    closeSockets()
                }
                try {
                    connected = true
                    deliver { events.connected(this@BluetoothLink) }
                    while (true) {
                        val text = input.readUTF()
                        deliver { events.received(this@BluetoothLink, text) }
                    }
                } finally {
                    writer.cancel()
                }
            } catch (e: IOException) {
                deliver { events.lost(this@BluetoothLink, connected) }
            } catch (e: SecurityException) {
                deliver { events.lost(this@BluetoothLink, connected) }
            } finally {
                closeSockets()
            }
        }
    }

    private suspend fun deliver(block: () -> Unit) = withContext(Dispatchers.Main) { if (!closed) block() }

    fun send(text: String) {
        outbox.trySend(text)
    }

    /** Ferme la liaison, après avoir envoyé [goodbye] si elle est établie. */
    fun close(goodbye: String? = null) {
        if (closed) return
        closed = true
        if (goodbye != null && socket?.isConnected == true) {
            outbox.trySend(goodbye)
            outbox.close()
            // Si l'envoi reste bloqué, on coupe quand même.
            scope.launch(Dispatchers.IO) {
                delay(1_500)
                closeSockets()
            }
        } else {
            outbox.close()
            closeSockets()
        }
    }

    /** Coupure immédiate, quand l'application se ferme. */
    fun abort() {
        closed = true
        outbox.close()
        closeSockets()
    }

    private fun closeSockets() {
        try {
            server?.close()
        } catch (e: IOException) {
            // Déjà fermé.
        }
        try {
            socket?.close()
        } catch (e: IOException) {
            // Déjà fermé.
        }
    }

    companion object {
        private const val SERVICE = "KBS DAMES"

        /** Identifiant propre à KBS DAMES. */
        private val ID: UUID = UUID.fromString("7b0c6f52-4b42-5344-9a3e-4441d5e51a01")
    }
}
