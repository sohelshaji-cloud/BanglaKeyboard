package com.bangla.keyboard

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Row(val id: Long, val day: String, val tm: String, val txt: String)

class Db(ctx: Context) : SQLiteOpenHelper(ctx, "hist.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE h(id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT, tm TEXT, txt TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}

    fun add(txt: String) {
        val t = txt.trim()
        if (t.isEmpty()) return
        val now = Date()
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        val h = SimpleDateFormat("HH:mm", Locale.US).format(now)
        writableDatabase.execSQL("INSERT INTO h(day,tm,txt) VALUES(?,?,?)", arrayOf<Any>(d, h, t))
    }

    fun list(q: String): List<Row> {
        val out = ArrayList<Row>()
        val c = readableDatabase.rawQuery("SELECT id,day,tm,txt FROM h WHERE txt LIKE ? ORDER BY id DESC", arrayOf("%$q%"))
        while (c.moveToNext()) out.add(Row(c.getLong(0), c.getString(1), c.getString(2), c.getString(3)))
        c.close()
        return out
    }

    fun del(id: Long) = writableDatabase.execSQL("DELETE FROM h WHERE id=?", arrayOf<Any>(id))
    fun delDay(d: String) = writableDatabase.execSQL("DELETE FROM h WHERE day=?", arrayOf<Any>(d))
}
