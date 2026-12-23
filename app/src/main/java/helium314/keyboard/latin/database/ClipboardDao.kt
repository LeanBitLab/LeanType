// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.content.ContentValues
import android.content.Context
import android.os.SystemClock
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import java.io.File
import java.io.IOException

/*
 possible extension for later: allow non-text
 setting whether to allow it at all (because it could be slow with large files)
 separate retention time setting
 add mime type column
 add file name column
 add hash column (sha 256) for quick unique check (check full content on hash conflict)
 more sophisticated content loading: some getContent that reads the file, with cache
 async file reads and writes
 caches should be dropped on low memory
 */

/** Class providing cached access to the clipboard table */
// currently we should not need to worry about synchronizing access (though maybe we could addClip in a coroutine, then it might be relevant)
class ClipboardDao private constructor(private val db: Database) {
    interface Listener {
        fun onClipInserted(position: Int)
        fun onClipsRemoved(removed: List<ClipboardHistoryEntry>)
        fun onClipMoved(oldPosition: Int, newPosition: Int)
        fun onClipChanged(position: Int) {}
    }

    var listener: Listener? = null

    var isClosed = false
        private set

    // we clean up old clips when a new clip is added, but not too frequently
    private var lastClearOldClips = 0L

    // cache is loaded at start and never dropped
    private val cache = mutableListOf<ClipboardHistoryEntry>().apply {
        db.readableDatabase.query(
            TABLE,
            arrayOf(COLUMN_ID, COLUMN_TIMESTAMP, COLUMN_PINNED, COLUMN_TEXT, COLUMN_IMAGE_URI),
            null,
            null,
            null,
            null,
            "$COLUMN_TIMESTAMP DESC"
        ).use {
            while (it.moveToNext()) {
                val text = it.getString(3) ?: ""
                val imageUri = if (it.isNull(4)) null else it.getString(4)
                add(ClipboardHistoryEntry(it.getLong(0), it.getLong(1), it.getInt(2) != 0, text, imageUri))
            }
        }
        sort()
    }

    @Synchronized
    fun addClip(timestamp: Long, pinned: Boolean, text: String, imageUri: String? = null, cleanUp: Boolean = true) {
        if (cleanUp) clearOldClips()
        val existingIndex = cache.indexOfFirst { it.text == text && it.imageUri == imageUri }
        if (existingIndex >= 0 && cache[existingIndex].timeStamp == timestamp)
            return // nothing to do
        if (existingIndex >= 0) {
            updateTimestampAt(existingIndex, timestamp)
            return
        }
        insertNewEntry(timestamp, pinned, text, imageUri)
        if (cleanUp) trimToMaxEntries()
    }

    @Synchronized
    private fun insertNewEntry(timestamp: Long, pinned: Boolean, text: String, imageUri: String?) {
        val cv = ContentValues(4)
        cv.put(COLUMN_TIMESTAMP, timestamp)
        cv.put(COLUMN_PINNED, pinned)
        cv.put(COLUMN_TEXT, text)
        if (imageUri != null) cv.put(COLUMN_IMAGE_URI, imageUri)
        val rowId = db.writableDatabase.insert(TABLE, null, cv)

        val entry = ClipboardHistoryEntry(rowId, timestamp, pinned, text, imageUri)
        cache.add(entry)
        cache.sort()
        listener?.onClipInserted(cache.indexOf(entry))
    }

    @Synchronized
    private fun updateTimestampAt(index: Int, timestamp: Long) {
        val entry = cache[index]
        entry.timeStamp = timestamp
        cache.sort()
        listener?.onClipMoved(index, cache.indexOf(entry))
        val cv = ContentValues(1)
        cv.put(COLUMN_TIMESTAMP, timestamp)
        db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ${entry.id}", null)
    }

    @Synchronized
    fun updateClipText(id: Long, newText: String) {
        val entry = cache.firstOrNull { it.id == id } ?: return
        entry.text = newText
        val cv = ContentValues(1)
        cv.put(COLUMN_TEXT, newText)
        db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ${entry.id}", null)
        val pos = cache.indexOf(entry)
        if (pos != -1) {
            listener?.onClipChanged(pos)
        }
    }

    @Synchronized
    fun isPinned(index: Int) = cache[index].isPinned

    @Synchronized
    fun getAt(index: Int) = cache[index]

    @Synchronized
    fun getClips(): List<ClipboardHistoryEntry> = cache.toList()

    @Synchronized
    fun get(id: Long) = cache.firstOrNull { it.id == id }

    @Synchronized
    fun count() = cache.size

    @Synchronized
    fun sort() = cache.sort()

    @Synchronized
    fun togglePinned(id: Long) {
        val entry = cache.firstOrNull { it.id == id } ?: return
        entry.isPinned = !entry.isPinned
        if (listener != null) {
            val oldPos = cache.indexOf(entry)
            cache.sort()
            val newPos = cache.indexOf(entry)
            listener?.onClipMoved(oldPos, newPos)
        } else {
            cache.sort()
        }
        val cv = ContentValues(1)
        cv.put(COLUMN_PINNED, entry.isPinned)
        db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ${entry.id}", null)
    }

    @Synchronized
    fun setPinned(id: Long, pinned: Boolean) {
        val entry = cache.firstOrNull { it.id == id } ?: return
        if (entry.isPinned == pinned) return
        entry.isPinned = pinned
        val cv = ContentValues(1)
        cv.put(COLUMN_PINNED, pinned)
        db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ${entry.id}", null)
    }

    // RecyclerView initiates this, so we don't call listener (or we'll get an IndexOutOfRangeException from RecyclerView)
    @Synchronized
    fun deleteClipAt(index: Int): ClipboardHistoryEntry? {
        if (index < 0 || index >= cache.size) return null
        val entry = cache[index]
        cache.remove(entry)
        db.writableDatabase.delete(TABLE, "$COLUMN_ID = ${entry.id}", null)
        return entry
    }

    @Synchronized
    fun deleteClipById(id: Long): ClipboardHistoryEntry? {
        val entry = cache.firstOrNull { it.id == id } ?: return null
        cache.remove(entry)
        db.writableDatabase.delete(TABLE, "$COLUMN_ID = ${entry.id}", null)
        return entry
    }

    /** Re-insert a previously deleted entry (for undo). */
    @Synchronized
    fun restoreClip(entry: ClipboardHistoryEntry) {
        val cv = ContentValues(5)
        // ids are reused: a clip copied since the delete may hold this one
        val idTaken = cache.any { it.id == entry.id }
        if (!idTaken) cv.put(COLUMN_ID, entry.id)
        cv.put(COLUMN_TIMESTAMP, entry.timeStamp)
        cv.put(COLUMN_PINNED, entry.isPinned)
        cv.put(COLUMN_TEXT, entry.text)
        if (entry.imageUri != null) cv.put(COLUMN_IMAGE_URI, entry.imageUri)
        val rowId = db.writableDatabase.insert(TABLE, null, cv)
        val restored = if (idTaken) ClipboardHistoryEntry(rowId, entry.timeStamp, entry.isPinned, entry.text, entry.imageUri) else entry
        cache.add(restored)
        cache.sort()
        listener?.onClipInserted(cache.indexOf(restored))
    }

    @Synchronized
    fun clearOldClips(now: Boolean = false) {
        if (listener != null)
            return // never clear when clipboard is visible
        if (!now && lastClearOldClips > SystemClock.elapsedRealtime() - 5 * 1000)
            return

        lastClearOldClips = SystemClock.elapsedRealtime()
        trimToMaxEntries()
        val retentionTime = Settings.getValues()?.mClipboardHistoryRetentionTime ?: 121L
        if (retentionTime == 121L) return // no limit
        val minTime = System.currentTimeMillis() - retentionTime * 60 * 1000L
        if (!cache.removeAll { it.timeStamp < minTime && !it.isPinned })
            return // nothing was removed

        db.writableDatabase.delete(TABLE, "$COLUMN_TIMESTAMP < $minTime AND $COLUMN_PINNED = 0", null)
    }

    /** Removes the oldest unpinned clips above the entry limit. Pinned clips don't count. */
    private fun trimToMaxEntries() {
        if (listener != null)
            return // never clear when clipboard is visible
        val maxEntries = Settings.getValues()?.mClipboardHistoryMaxEntries ?: return
        if (maxEntries > 500) return
        val excessIds = cache.filterNot { it.isPinned }.sortedByDescending { it.timeStamp }
            .drop(maxEntries).map { it.id }.toSet()
        if (excessIds.isEmpty()) return
        cache.removeAll { it.id in excessIds }
        db.writableDatabase.delete(TABLE, "$COLUMN_ID IN (${excessIds.joinToString()})", null)
    }

    @Synchronized
    fun clearNonPinned() {
        val removed = cache.filterNot { it.isPinned }
        if (removed.isEmpty()) return
        cache.removeAll(removed)
        listener?.onClipsRemoved(removed)
        db.writableDatabase.delete(TABLE, "$COLUMN_PINNED = 0", null)
    }

    @Synchronized
    fun clear() {
        if (cache.isEmpty()) return
        val removed = cache.toList()
        cache.clear()
        listener?.onClipsRemoved(removed)
        db.writableDatabase.delete(TABLE, null, null)
    }

    companion object {
        private const val TAG = "ClipboardDao"

        private const val TABLE = "CLIPBOARD"
        // it's possible timestamp is not unique, so we use a separate ID
        // ID is generated and returned on insert, see https://sqlite.org/rowidtable.html
        private const val COLUMN_ID = "ID"
        private const val COLUMN_TIMESTAMP = "TIMESTAMP"
        private const val COLUMN_PINNED = "PINNED"
        private const val COLUMN_TEXT = "TEXT" // we could enforce unique text, but that's only necessary if we can drop the cache (later)
        private const val COLUMN_IMAGE_URI = "IMAGE_URI"
        const val CREATE_TABLE = """
            CREATE TABLE $TABLE (
                $COLUMN_ID INTEGER PRIMARY KEY,
                $COLUMN_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_PINNED TINYINT NOT NULL,
                $COLUMN_TEXT TEXT,
                $COLUMN_IMAGE_URI TEXT
            )
        """

        private var instance: ClipboardDao? = null

        /** Returns the instance or creates a new one. Returns null if instance can't be created (e.g. no access to db due to device being locked) */
        @Synchronized
        fun getInstance(context: Context): ClipboardDao? {
            if (instance == null)
                try {
                    instance = ClipboardDao(Database.getInstance(context))
                } catch (e: Throwable) {
                    Log.e(TAG, "can't create ClipboardDao", e)
                }
            return instance
        }

        /** Copies the database to [target], with the changes that are only in its write-ahead log. */
        @Synchronized
        fun copyDatabase(context: Context, target: File) {
            val file = context.getDatabasePath(Database.NAME)
            val dao = getInstance(context)
            if (dao == null) {
                file.copyTo(target, overwrite = true)
                return
            }
            synchronized(dao) { // no changes meanwhile
                dao.db.writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use {
                    if (it.moveToFirst() && it.getInt(0) != 0) throw IOException("clipboard database is busy")
                }
                file.copyTo(target, overwrite = true)
            }
        }

        @Synchronized
        fun closeInstance() {
            instance?.let {
                synchronized(it) { // let a running read or write finish first
                    it.isClosed = true
                    it.db.close()
                }
            }
            instance = null
        }
    }
}
