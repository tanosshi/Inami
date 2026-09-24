package com.tanos.inami.remote.server.routes

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext

/** Carries the request's live authorization through suspended host repository/transaction work. */
class RemoteMutationAuthorization(val check: suspend () -> Unit) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RemoteMutationAuthorization>
}

/** Host gateways call immediately before mutating, after their last suspended read. */
suspend fun recheckRemoteMutation() { currentCoroutineContext()[RemoteMutationAuthorization]?.check?.invoke() }
