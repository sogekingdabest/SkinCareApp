package com.monsteraltech.skincare.testing

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.util.Log
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import com.monsteraltech.skincare.analysis.AnalysisConfiguration
import com.monsteraltech.skincare.analysis.AnalysisOutcome
import com.monsteraltech.skincare.analysis.AsyncImageProcessor
import com.monsteraltech.skincare.analysis.NativeAnalysisEngines
import com.monsteraltech.skincare.analysis.comparison.ObservationComparisonPreparer
import com.monsteraltech.skincare.analysis.comparison.PreparedObservationComparison
import com.monsteraltech.skincare.body.mole.domain.model.MoleObservation
import com.monsteraltech.skincare.camera.OpenCvCameraFrameDecoder
import com.monsteraltech.skincare.data.image.PrivateImageStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Lo que usa OpenCV en la app, con las piezas del grafo real. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface OpenCvClients {
    fun engines(): NativeAnalysisEngines
    fun comparison(): ObservationComparisonPreparer
    fun frameDecoder(): OpenCvCameraFrameDecoder
    fun images(): PrivateImageStore
}

/**
 * Solo para pruebas: usa OpenCV en un proceso propio y recién creado, como cuando Android restaura
 * una pantalla sin pasar por la principal ni por la cámara. En el proceso de las pruebas no sirve
 * comprobarlo, porque cualquier prueba anterior puede haber cargado ya la biblioteca.
 */
class ColdOpenCvService : Service() {
    enum class Client { ANALYSIS, COMPARISON, CAMERA }

    private val clients by lazy { EntryPointAccessors.fromApplication(this, OpenCvClients::class.java) }

    override fun onBind(intent: Intent): IBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            val client = Client.entries.getOrNull(code - FIRST_CALL_TRANSACTION)
                ?: return super.onTransact(code, data, reply, flags)
            val answer = try {
                runBlocking { use(client) }
            } catch (error: Throwable) {
                Log.e("ColdOpenCv", "Falla $client en un proceso nuevo", error)
                error.toString()
            }
            reply?.writeInt(Process.myPid())
            reply?.writeString(answer)
            return true
        }
    }

    /** Cada prueba necesita un proceso sin nada cargado. */
    override fun onDestroy() {
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }

    /** Devuelve [OK] o por qué no ha funcionado. */
    private suspend fun use(client: Client): String = when (client) {
        Client.ANALYSIS -> analyze()
        Client.COMPARISON -> compare()
        Client.CAMERA -> decodeFrame()
    }

    private suspend fun analyze(): String {
        val runner = AsyncImageProcessor(clients.engines(), Dispatchers.Default)
        val photo = syntheticLesion()
        // Márgenes amplios: aquí no se mide la velocidad del emulador.
        val config = AnalysisConfiguration(timeoutMs = 90_000, aiTimeoutMs = 40_000, abcdeTimeoutMs = 40_000)
        return try {
            when (val outcome = runner.processImage(photo, config = config)) {
                is AnalysisOutcome.Complete -> OK
                else -> outcome.toString()
            }
        } finally {
            runner.close()
            photo.recycle()
        }
    }

    private suspend fun compare(): String {
        val photo = syntheticLesion()
        val source = File.createTempFile("cold-opencv-", ".png", cacheDir)
        var reference: String? = null
        return try {
            source.outputStream().use { check(photo.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            val saved = clients.images().save(source, "cold-opencv").also { reference = it }
            when (val prepared = clients.comparison().prepare(photo, MoleObservation("o", "m", saved, 0L))) {
                is PreparedObservationComparison.Ready -> OK
                is PreparedObservationComparison.Abstained -> prepared.toString()
            }
        } finally {
            reference?.let(clients.images()::delete)
            source.delete()
            photo.recycle()
        }
    }

    private fun decodeFrame(): String {
        val image = grayFrame()
        return clients.frameDecoder().decode(image, includeColor = false).use { frame ->
            if (frame.width == 3 && frame.height == 2) OK else "${frame.width}x${frame.height}"
        }
    }

    private fun grayFrame(): ImageProxy {
        val plane = answering<ImageProxy.PlaneProxy>(
            "getBuffer" to ByteBuffer.wrap(ByteArray(6)), "getRowStride" to 3, "getPixelStride" to 1
        )
        return answering(
            "getWidth" to 3, "getHeight" to 2, "getPlanes" to arrayOf(plane),
            "getImageInfo" to answering<ImageInfo>("getRotationDegrees" to 0)
        )
    }

    private inline fun <reified T> answering(vararg answers: Pair<String, Any>): T {
        val values = answers.toMap()
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            values.getValue(method.name)
        } as T
    }

    companion object {
        const val OK = "ok"
    }
}
