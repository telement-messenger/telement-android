/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package config.telement

import extension.readLocalProperty
import org.gradle.api.Project

/**
 * Telement's own Firebase project, with one Android app per build type.
 */
data class FirebaseProject(
    val projectId: String,
    val senderId: String,
    val apiKey: String,
    val releaseAppId: String,
    val debugAppId: String,
    val nightlyAppId: String,
)

/**
 * The Firebase project from the environment or local.properties, or null unless every value is set. Builds without it
 * have no Firebase push.
 */
fun Project.firebaseProject(): FirebaseProject? {
    return FirebaseProject(
        projectId = buildKey("TELEMENT_ANDROID_FIREBASE_PROJECT_ID", "telement.firebase.projectId") ?: return null,
        senderId = buildKey("TELEMENT_ANDROID_FIREBASE_SENDER_ID", "telement.firebase.senderId") ?: return null,
        apiKey = buildKey("TELEMENT_ANDROID_FIREBASE_API_KEY", "telement.firebase.apiKey") ?: return null,
        releaseAppId = buildKey("TELEMENT_ANDROID_FIREBASE_APP_ID", "telement.firebase.appId") ?: return null,
        debugAppId = buildKey("TELEMENT_ANDROID_FIREBASE_APP_ID_DEBUG", "telement.firebase.appIdDebug") ?: return null,
        nightlyAppId = buildKey("TELEMENT_ANDROID_FIREBASE_APP_ID_NIGHTLY", "telement.firebase.appIdNightly") ?: return null,
    )
}

private fun Project.buildKey(environmentVariable: String, localProperty: String): String? {
    return (System.getenv(environmentVariable) ?: readLocalProperty(localProperty))?.trim()?.ifEmpty { null }
}
