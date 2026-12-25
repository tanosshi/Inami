package com.tanos.inami.network.http

import okhttp3.Request

private object AskedByPerson

/** Someone is waiting for this request, so a cool-down of its host, which is meant for background work, doesn't hold it back. */
fun Request.Builder.askedByPerson(): Request.Builder = tag(AskedByPerson::class.java, AskedByPerson)

internal val Request.isAskedByPerson: Boolean get() = tag(AskedByPerson::class.java) != null
