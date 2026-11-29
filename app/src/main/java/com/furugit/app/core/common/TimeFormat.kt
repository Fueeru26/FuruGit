package com.furugit.app.core.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun fmtTime(ms: Long): String = SimpleDateFormat("d MMM yyyy HH:mm", Locale("id")).format(Date(ms))

/** Tanggal ringkas untuk daftar: 22/01/24 00.55 */
fun fmtShort(ms: Long): String = SimpleDateFormat("dd/MM/yy HH.mm", Locale("id")).format(Date(ms))
