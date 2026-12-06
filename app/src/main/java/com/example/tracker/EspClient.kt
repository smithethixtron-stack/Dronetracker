package com.example.tracker

import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class EspClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(500, TimeUnit.MILLISECONDS)
        .readTimeout(500, TimeUnit.MILLISECONDS)
        .build()

    var baseUrl: String = "http://192.168.4.1"

    fun move(pan: Int, tilt: Int) = get("$baseUrl/move?pan=$pan&tilt=$tilt")
    fun setLock(on: Boolean) = get("$baseUrl/lock?on=${if (on) 1 else 0}")

    private fun get(url: String) {
        http.newCall(Request.Builder().url(url).build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { }
            override fun onResponse(call: Call, response: Response) { response.close() }
        })
    }
}