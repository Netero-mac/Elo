package com.netero.elo.util

import android.content.Context

object Prefs {
    private const val FILE = "elo"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isSharing(ctx: Context): Boolean = sp(ctx).getBoolean("sharing", true)
    fun setSharing(ctx: Context, value: Boolean) =
        sp(ctx).edit().putBoolean("sharing", value).apply()

    fun selectedCircle(ctx: Context): String? = sp(ctx).getString("circle", null)
    fun setSelectedCircle(ctx: Context, id: String) =
        sp(ctx).edit().putString("circle", id).apply()

    fun myName(ctx: Context): String? = sp(ctx).getString("name", null)
    fun setMyName(ctx: Context, name: String) =
        sp(ctx).edit().putString("name", name).apply()

    fun setupHidden(ctx: Context): Boolean = sp(ctx).getBoolean("setup_hidden", false)
    fun hideSetup(ctx: Context) = sp(ctx).edit().putBoolean("setup_hidden", true).apply()

    fun clear(ctx: Context) = sp(ctx).edit().clear().apply()
}
