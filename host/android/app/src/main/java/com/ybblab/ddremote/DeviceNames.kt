// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package com.ybblab.ddremote

import android.annotation.SuppressLint

/** How devices are named on screen: "Name (Model)", with the model left out when the name already says it. */
object DeviceNames {
    /** A model as a person knows it. Older controllers sent "MacBook Air · Apple M3"; only the first part is the model. */
    fun friendlyModel(model: String): String = model.substringBefore(" · ").trim()

    /** The maker's name, or empty where the system leaves Android's "unknown" placeholder (as emulators do). */
    val manufacturer: String by lazy {
        android.os.Build.MANUFACTURER.trim().takeUnless { it.equals(android.os.Build.UNKNOWN, ignoreCase = true) }.orEmpty()
    }

    /** The model to put after [name], or empty when there is none or the name already contains it. */
    fun modelSuffix(name: String, model: String): String {
        val friendly = friendlyModel(model)
        return if (friendly.isEmpty() || name.contains(friendly, ignoreCase = true)) "" else friendly
    }

    /**
     * This phone's marketing name when the system publishes one in the standard properties; empty otherwise,
     * because a bare model code (such as "PJE110") tells a person nothing.
     */
    val phoneMarketName: String by lazy {
        MARKET_NAME_PROPS.firstNotNullOfOrNull { key -> systemProperty(key).trim().takeIf { it.isNotEmpty() } }.orEmpty()
    }

    private val MARKET_NAME_PROPS = listOf(
        "ro.product.marketname",
        "ro.product.vendor.marketname",
        "ro.product.odm.marketname",
        "ro.config.marketing_name",
    )

    @SuppressLint("PrivateApi")
    private fun systemProperty(key: String): String = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, key) as? String
    }.getOrNull().orEmpty()
}
