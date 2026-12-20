package com.genjarvis.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/** Persistent, on-device Jarvis notes, reminders, and instructor context. */
class CoreStore(context: Context) : SQLiteOpenHelper(context, "gen_jarvis.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY AUTOINCREMENT, body TEXT NOT NULL, created_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, body TEXT NOT NULL, due_at INTEGER NOT NULL, done INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE lessons (kind TEXT PRIMARY KEY NOT NULL, body TEXT NOT NULL, updated_at INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Keep persisted user data. Migrations should be additive and versioned.
    }

    @Synchronized
    fun addNote(body: String): Long {
        require(body.isNotBlank() && body.length <= 4000) { "Not metni 1–4000 karakter olmalı." }
        val values = ContentValues().apply {
            put("body", body.trim())
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("notes", null, values)
    }

    @Synchronized
    fun notes(): JSONArray {
        val result = JSONArray()
        readableDatabase.rawQuery("SELECT id, body, created_at FROM notes ORDER BY id DESC LIMIT 100", null).use { cursor ->
            while (cursor.moveToNext()) {
                result.put(JSONObject().put("id", cursor.getLong(0)).put("text", cursor.getString(1)).put("createdAt", cursor.getLong(2)))
            }
        }
        return result
    }

    @Synchronized
    fun deleteNote(id: Long): Boolean = writableDatabase.delete("notes", "id=?", arrayOf(id.toString())) > 0

    @Synchronized
    fun addReminder(body: String, dueAt: Long): Long {
        require(body.isNotBlank() && body.length <= 1000) { "Hatırlatıcı metni 1–1000 karakter olmalı." }
        require(dueAt > System.currentTimeMillis()) { "Hatırlatma zamanı gelecekte olmalı." }
        val values = ContentValues().apply {
            put("body", body.trim())
            put("due_at", dueAt)
            put("done", 0)
        }
        return writableDatabase.insertOrThrow("reminders", null, values)
    }

    @Synchronized
    fun reminders(): JSONArray {
        val result = JSONArray()
        readableDatabase.rawQuery("SELECT id, body, due_at, done FROM reminders WHERE done=0 ORDER BY due_at LIMIT 100", null).use { cursor ->
            while (cursor.moveToNext()) {
                result.put(JSONObject().put("id", cursor.getLong(0)).put("text", cursor.getString(1)).put("dueAt", cursor.getLong(2)).put("done", cursor.getInt(3) != 0))
            }
        }
        return result
    }

    @Synchronized
    fun markReminderDone(id: Long) {
        writableDatabase.update("reminders", ContentValues().apply { put("done", 1) }, "id=?", arrayOf(id.toString()))
    }

    @Synchronized
    fun putLesson(kind: String, body: String) {
        require(kind in setOf("personality", "rules", "knowledge", "voice")) { "Bilinmeyen eğitim alanı." }
        require(body.length <= 12000) { "Eğitim metni 12000 karakteri aşamaz." }
        val values = ContentValues().apply {
            put("kind", kind)
            put("body", body.trim())
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("lessons", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun lessons(): JSONObject {
        val result = JSONObject()
        readableDatabase.rawQuery("SELECT kind, body, updated_at FROM lessons", null).use { cursor ->
            while (cursor.moveToNext()) {
                result.put(cursor.getString(0), JSONObject().put("text", cursor.getString(1)).put("updatedAt", cursor.getLong(2)))
            }
        }
        return result
    }
}
