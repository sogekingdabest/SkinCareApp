package com.monsteraltech.skincare.analysis

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.monsteraltech.skincare.testing.ColdOpenCvService
import com.monsteraltech.skincare.testing.ColdOpenCvService.Client
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android puede restaurar una pantalla en un proceso nuevo, sin pasar por la principal ni por la cámara. */
@RunWith(AndroidJUnit4::class)
class OpenCvColdProcessTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun aPhotoIsAnalyzedCompletely() = assertWorksInANewProcess(Client.ANALYSIS)

    @Test fun aPhotoIsComparedWithThePreviousOne() = assertWorksInANewProcess(Client.COMPARISON)

    @Test fun aCameraFrameIsDecoded() = assertWorksInANewProcess(Client.CAMERA)

    private fun assertWorksInANewProcess(client: Client) {
        val connected = CompletableFuture<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) { connected.complete(service) }
            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        val intent = Intent(context, ColdOpenCvService::class.java)
        assertTrue(context.bindService(intent, connection, Context.BIND_AUTO_CREATE))
        val died = CountDownLatch(1)
        val answer = try {
            val service = connected.get(30, TimeUnit.SECONDS)
            service.linkToDeath({ died.countDown() }, 0)
            ask(service, client)
        } finally {
            context.unbindService(connection)
        }
        // La siguiente prueba no puede reutilizar este proceso.
        assertTrue("El proceso de $client sigue vivo", died.await(30, TimeUnit.SECONDS))
        assertEquals(ColdOpenCvService.OK, answer)
    }

    private fun ask(service: IBinder, client: Client): String? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            assertTrue(service.transact(IBinder.FIRST_CALL_TRANSACTION + client.ordinal, data, reply, 0))
            assertNotEquals("Se ha usado el proceso de las pruebas", Process.myPid(), reply.readInt())
            return reply.readString()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
