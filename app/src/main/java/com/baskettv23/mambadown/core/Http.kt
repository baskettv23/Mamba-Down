package com.baskettv23.mambadown.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class HttpError(val code: Int, val body: String) : IOException("HTTP $code: ${body.take(200)}")

object Http {
    private val httpsOnly = Interceptor { chain ->
        val r = chain.request()
        if (!r.url.isHttps) throw IOException("Solo HTTPS: texto claro bloqueado (${r.url.host})")
        chain.proceed(r)
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(httpsOnly)
        .addNetworkInterceptor(httpsOnly)
        .build()

    /** Cliente para descargas: HTTP/1.1 para que cada parte use su propia conexión TCP. */
    val dl: OkHttpClient = client.newBuilder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectionPool(ConnectionPool(32, 5, TimeUnit.MINUTES))
        .readTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun req(url: String, bearer: String? = null): Request.Builder =
        Request.Builder().url(url).header("User-Agent", "MambaDown/1.0").also {
            if (bearer != null) it.header("Authorization", "Bearer $bearer")
        }

    suspend fun text(r: Request): String = withContext(Dispatchers.IO) {
        client.newCall(r).execute().use { resp ->
            val b = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw HttpError(resp.code, b)
            b
        }
    }

    suspend fun get(url: String, bearer: String? = null): JSONObject =
        JSONObject(text(req(url, bearer).get().build()))

    suspend fun post(url: String, body: RequestBody, bearer: String? = null): JSONObject {
        val t = text(req(url, bearer).post(body).build())
        return if (t.isBlank()) JSONObject() else JSONObject(t)
    }
}
