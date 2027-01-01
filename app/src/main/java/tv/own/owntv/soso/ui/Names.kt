package tv.own.owntv.soso.ui

import java.util.Locale

/** 21 400, the way it is written in the language of the app. */
fun grouped(n: Int): String = "%,d".format(Locale.getDefault(), n)
