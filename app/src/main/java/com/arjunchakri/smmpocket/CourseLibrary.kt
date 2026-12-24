package com.arjunchakri.smmpocket

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/** Persistent, deduplicated local catalogue of every course the user has browsed or loaded. */
class CourseLibrary(context: Context) : SQLiteOpenHelper(context, "smm2-course-library.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE courses (
                course_id TEXT PRIMARY KEY,
                course_json TEXT NOT NULL,
                source TEXT NOT NULL,
                feed TEXT NOT NULL,
                saved_at INTEGER NOT NULL
            )"""
        )
        db.execSQL("CREATE INDEX courses_saved_at ON courses(saved_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun saveCourses(raw: String, source: String, feed: String): Int {
        val courses = JSONArray(raw)
        val db = writableDatabase
        var saved = 0
        db.beginTransaction()
        try {
            for (i in 0 until courses.length()) {
                val course = courses.optJSONObject(i) ?: continue
                val id = course.optString("course_id").uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
                if (id.length != 9) continue
                course.put("course_id", id)
                course.put("_source", source.ifBlank { "Course World" })
                course.put("_feed", feed.ifBlank { "search" })
                val values = ContentValues().apply {
                    put("course_id", id)
                    put("course_json", course.toString())
                    put("source", source.ifBlank { "Course World" })
                    put("feed", feed.ifBlank { "search" })
                    put("saved_at", System.currentTimeMillis())
                }
                db.insertWithOnConflict("courses", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                saved++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return saved
    }

    @Synchronized
    fun listCourses(): JSONArray {
        val result = JSONArray()
        readableDatabase.rawQuery(
            "SELECT course_json, source, feed, saved_at FROM courses ORDER BY saved_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val course = JSONObject(cursor.getString(0))
                course.put("_source", cursor.getString(1))
                course.put("_feed", cursor.getString(2))
                course.put("_savedAt", cursor.getLong(3))
                result.put(course)
            }
        }
        return result
    }

    @Synchronized
    fun count(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM courses", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }
}
