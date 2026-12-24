package coredevices.pebble.util

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.FirebaseUser
import dev.gitlive.firebase.auth.auth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * Firebase.auth throws IllegalStateException when Firebase was never initialized (no real
 * google-services.json, e.g. the Ubuntu Touch / desktop build). Screens that only want to know
 * "who is signed in" must treat that as "nobody", not crash composition.
 */
internal inline fun <T> firebaseOrNull(block: () -> T?): T? =
    try {
        block()
    } catch (e: IllegalStateException) {
        null
    }

/** Emits a single null instead of failing if Firebase is unavailable when collected. */
internal fun <T> Flow<T?>.nullIfFirebaseUnavailable(): Flow<T?> = catch { e ->
    if (e is IllegalStateException) emit(null) else throw e
}

/** The signed-in user, or null when signed out or Firebase is unavailable. */
fun safeFirebaseCurrentUser(): FirebaseUser? = firebaseOrNull { Firebase.auth.currentUser }

/** Auth-state flow that yields null (signed out) when Firebase is unavailable. */
fun safeFirebaseAuthState(): Flow<FirebaseUser?> =
    flow { emitAll(Firebase.auth.authStateChanged) }.nullIfFirebaseUnavailable()

/** Id-token flow that yields null (signed out) when Firebase is unavailable. */
fun safeFirebaseIdTokenChanged(): Flow<FirebaseUser?> =
    flow { emitAll(Firebase.auth.idTokenChanged) }.nullIfFirebaseUnavailable()
