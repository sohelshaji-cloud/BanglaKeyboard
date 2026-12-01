package com.bangla.keyboard

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** id >= 0 : a saved text.  id == -1 : a day header.  id == -2 : the pinned section header. */
data class Row(val id: Long, val day: String, val tm: String, val txt: String, val pin: Boolean = false)

class Db(ctx: Context) : SQLiteOpenHelper(ctx, "hist.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE h(id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT, tm TEXT, txt TEXT, pin INTEGER DEFAULT 0)")
    }

    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {
        if (o < 2) db.execSQL("ALTER TABLE h ADD COLUMN pin INTEGER DEFAULT 0")
    }

    fun add(txt: String) {
        val t = txt.trim()
        if (t.isEmpty()) return
        val now = Date()
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        val h = SimpleDateFormat("HH:mm", Locale.US).format(now)
        writableDatabase.execSQL("INSERT INTO h(day,tm,txt,pin) VALUES(?,?,?,0)", arrayOf<Any>(d, h, t))
    }

    private fun read(c: android.database.Cursor): List<Row> {
        val out = ArrayList<Row>()
        while (c.moveToNext()) out.add(Row(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) == 1))
        c.close()
        return out
    }

    fun list(q: String): List<Row> =
        read(readableDatabase.rawQuery(
            "SELECT id,day,tm,txt,pin FROM h WHERE txt LIKE ? ORDER BY id DESC", arrayOf("%$q%")))

    fun pinned(): List<Row> =
        read(readableDatabase.rawQuery(
            "SELECT id,day,tm,txt,pin FROM h WHERE pin=1 ORDER BY id DESC LIMIT 30", null))

    fun setPin(id: Long, v: Boolean) =
        writableDatabase.execSQL("UPDATE h SET pin=? WHERE id=?", arrayOf<Any>(if (v) 1 else 0, id))

    fun del(id: Long) = writableDatabase.execSQL("DELETE FROM h WHERE id=?", arrayOf<Any>(id))

    fun delDay(d: String) = writableDatabase.execSQL("DELETE FROM h WHERE day=?", arrayOf<Any>(d))
}
