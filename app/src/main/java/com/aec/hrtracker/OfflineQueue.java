package com.aec.hrtracker;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public class OfflineQueue extends SQLiteOpenHelper {
    private static final String DB_NAME = "aec_locations.db";
    private static final int DB_VERSION = 1;
    private static final String TABLE = "queue";
    private static final int MAX_ROWS = 5000;

    public static class LogItem {
        public long id;
        public String empCode;
        public String empName;
        public double lat;
        public double lng;
        public float accuracy;
        public float speed;
        public int battery;
        public String recordedAt;
    }

    public OfflineQueue(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS " + TABLE + " (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "emp_code TEXT NOT NULL, " +
            "emp_name TEXT, " +
            "lat REAL NOT NULL, " +
            "lng REAL NOT NULL, " +
            "accuracy REAL, " +
            "speed REAL, " +
            "battery INTEGER, " +
            "recorded_at TEXT NOT NULL)"
        );
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE);
        onCreate(db);
    }

    public synchronized void enqueue(String empCode, String empName, double lat, double lng,
                                     float accuracy, float speed, int battery, String recordedAt) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("emp_code", empCode);
        cv.put("emp_name", empName);
        cv.put("lat", lat);
        cv.put("lng", lng);
        cv.put("accuracy", accuracy);
        cv.put("speed", speed);
        cv.put("battery", battery);
        cv.put("recorded_at", recordedAt);
        db.insert(TABLE, null, cv);

        // Trim oldest if queue exceeds MAX_ROWS
        db.execSQL(
            "DELETE FROM " + TABLE + " WHERE id NOT IN (" +
            "SELECT id FROM " + TABLE + " ORDER BY id DESC LIMIT " + MAX_ROWS + ")"
        );
    }

    public synchronized List<LogItem> peekBatch(int limit) {
        List<LogItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery(
            "SELECT id, emp_code, emp_name, lat, lng, accuracy, speed, battery, recorded_at " +
            "FROM " + TABLE + " ORDER BY id ASC LIMIT " + limit,
            null
        );
        try {
            while (c.moveToNext()) {
                LogItem item = new LogItem();
                item.id = c.getLong(0);
                item.empCode = c.getString(1);
                item.empName = c.getString(2);
                item.lat = c.getDouble(3);
                item.lng = c.getDouble(4);
                item.accuracy = c.getFloat(5);
                item.speed = c.getFloat(6);
                item.battery = c.getInt(7);
                item.recordedAt = c.getString(8);
                list.add(item);
            }
        } finally {
            c.close();
        }
        return list;
    }

    public synchronized void deleteUpToId(long maxId) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE, "id <= ?", new String[]{String.valueOf(maxId)});
    }

    public synchronized int count() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE, null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }
}
