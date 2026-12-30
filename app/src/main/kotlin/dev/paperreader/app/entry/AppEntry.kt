package dev.paperreader.app.entry

import android.content.Context
import android.content.Intent
import dev.paperreader.app.MainActivity

internal const val ACTION_SEARCH = "dev.paperreader.app.action.SEARCH"
internal const val ACTION_CONTINUE_READING = "dev.paperreader.app.action.CONTINUE_READING"

internal fun continueReadingIntent(context: Context): Intent =
    Intent(ACTION_CONTINUE_READING).setClass(context, MainActivity::class.java)

internal fun launcherIntent(context: Context): Intent =
    Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setClass(context, MainActivity::class.java)
