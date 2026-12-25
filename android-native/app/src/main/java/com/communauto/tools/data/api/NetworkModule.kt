package com.communauto.tools.data.api

import com.communauto.tools.BuildConfig
import com.communauto.tools.data.auth.WebCookieInterceptor
import com.communauto.tools.data.auth.WebCookies
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object NetworkModule {

    fun httpClient(cookies: WebCookies): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addNetworkInterceptor(WebCookieInterceptor(cookies))
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC))
            }
        }
        .build()

    fun api(http: OkHttpClient, baseUrl: HttpUrl): CommunautoApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(http)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(CommunautoApi::class.java)
}
