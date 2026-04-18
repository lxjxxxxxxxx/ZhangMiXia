package com.example.myapplication.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class PasswordManagerDbHelper(context: Context) : SQLiteOpenHelper(
    context,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_CATEGORIES (
                $COLUMN_CATEGORY_ID TEXT PRIMARY KEY,
                $COLUMN_CATEGORY_NAME TEXT NOT NULL,
                $COLUMN_CATEGORY_IS_DEFAULT INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_ACCOUNTS (
                $COLUMN_ACCOUNT_ID TEXT PRIMARY KEY,
                $COLUMN_ACCOUNT_TITLE TEXT NOT NULL,
                $COLUMN_ACCOUNT_USERNAME TEXT NOT NULL,
                $COLUMN_ACCOUNT_PASSWORD TEXT NOT NULL,
                $COLUMN_ACCOUNT_WEBSITE TEXT NOT NULL,
                $COLUMN_ACCOUNT_NOTES TEXT NOT NULL,
                $COLUMN_ACCOUNT_CATEGORY_ID TEXT NOT NULL,
                $COLUMN_ACCOUNT_CREATED_AT INTEGER NOT NULL,
                $COLUMN_ACCOUNT_UPDATED_AT INTEGER NOT NULL,
                FOREIGN KEY($COLUMN_ACCOUNT_CATEGORY_ID) REFERENCES $TABLE_CATEGORIES($COLUMN_CATEGORY_ID)
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_REMOTE_BACKUP_CONFIG (
                $COLUMN_REMOTE_CONFIG_ID INTEGER PRIMARY KEY,
                $COLUMN_REMOTE_HOST TEXT NOT NULL,
                $COLUMN_REMOTE_PORT TEXT NOT NULL,
                $COLUMN_REMOTE_USERNAME TEXT NOT NULL,
                $COLUMN_REMOTE_PASSWORD TEXT NOT NULL,
                $COLUMN_REMOTE_DIRECTORY TEXT NOT NULL,
                $COLUMN_REMOTE_FILE_NAME TEXT NOT NULL,
                $COLUMN_REMOTE_WEBDAV_USE_HTTPS INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        insertDefaultCategory(db)
        insertDefaultRemoteBackupConfig(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_ACCOUNTS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_CATEGORIES")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_REMOTE_BACKUP_CONFIG")
        onCreate(db)
    }

    fun getAllAccounts(): List<Account> {
        val cursor = readableDatabase.query(
            TABLE_ACCOUNTS,
            null,
            null,
            null,
            null,
            null,
            "$COLUMN_ACCOUNT_CREATED_AT ASC"
        )

        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    add(it.toAccount())
                }
            }
        }
    }

    fun getAccountById(accountId: String): Account? {
        val cursor = readableDatabase.query(
            TABLE_ACCOUNTS,
            null,
            "$COLUMN_ACCOUNT_ID = ?",
            arrayOf(accountId),
            null,
            null,
            null
        )

        return cursor.use {
            if (it.moveToFirst()) it.toAccount() else null
        }
    }

    fun insertAccount(account: Account) {
        insertAccount(account, writableDatabase)
    }

    fun updateAccount(account: Account) {
        writableDatabase.update(
            TABLE_ACCOUNTS,
            account.toContentValues(),
            "$COLUMN_ACCOUNT_ID = ?",
            arrayOf(account.id)
        )
    }

    fun deleteAccount(accountId: String) {
        writableDatabase.delete(
            TABLE_ACCOUNTS,
            "$COLUMN_ACCOUNT_ID = ?",
            arrayOf(accountId)
        )
    }

    fun getAllCategories(): List<Category> {
        val cursor = readableDatabase.query(
            TABLE_CATEGORIES,
            null,
            null,
            null,
            null,
            null,
            "$COLUMN_CATEGORY_IS_DEFAULT DESC, rowid ASC"
        )

        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    add(it.toCategory())
                }
            }
        }
    }

    fun getCategoryById(categoryId: String): Category? {
        val cursor = readableDatabase.query(
            TABLE_CATEGORIES,
            null,
            "$COLUMN_CATEGORY_ID = ?",
            arrayOf(categoryId),
            null,
            null,
            null
        )

        return cursor.use {
            if (it.moveToFirst()) it.toCategory() else null
        }
    }

    fun insertCategory(category: Category) {
        insertCategory(category, writableDatabase)
    }

    fun getRemoteBackupConfig(): RemoteBackupConfig {
        val cursor = readableDatabase.query(
            TABLE_REMOTE_BACKUP_CONFIG,
            null,
            "$COLUMN_REMOTE_CONFIG_ID = ?",
            arrayOf(REMOTE_CONFIG_SINGLETON_ID.toString()),
            null,
            null,
            null
        )

        return cursor.use {
            if (it.moveToFirst()) {
                RemoteBackupConfig(
                    host = it.getString(it.getColumnIndexOrThrow(COLUMN_REMOTE_HOST)),
                    port = it.getString(it.getColumnIndexOrThrow(COLUMN_REMOTE_PORT)),
                    username = it.getString(it.getColumnIndexOrThrow(COLUMN_REMOTE_USERNAME)),
                    password = it.getString(it.getColumnIndexOrThrow(COLUMN_REMOTE_PASSWORD)),
                    remoteDirectory = it.getString(it.getColumnIndexOrThrow(COLUMN_REMOTE_DIRECTORY)),
                    fileName = it.getString(it.getColumnIndexOrThrow(COLUMN_REMOTE_FILE_NAME)),
                    webDavUseHttps = it.getInt(it.getColumnIndexOrThrow(COLUMN_REMOTE_WEBDAV_USE_HTTPS)) == 1
                )
            } else {
                RemoteBackupConfig()
            }
        }
    }

    fun updateRemoteBackupConfig(config: RemoteBackupConfig) {
        writableDatabase.insertWithOnConflict(
            TABLE_REMOTE_BACKUP_CONFIG,
            null,
            config.toContentValues(),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun updateCategory(category: Category) {
        writableDatabase.update(
            TABLE_CATEGORIES,
            category.toContentValues(),
            "$COLUMN_CATEGORY_ID = ?",
            arrayOf(category.id)
        )
    }

    fun deleteCategoryAndMigrateAccounts(categoryId: String): Int {
        if (categoryId == Category.DEFAULT_CATEGORY_ID) return 0

        val db = writableDatabase
        db.beginTransaction()
        return try {
            val migratedCount = countRows(
                db,
                TABLE_ACCOUNTS,
                "$COLUMN_ACCOUNT_CATEGORY_ID = ?",
                arrayOf(categoryId)
            )

            val updatedAt = System.currentTimeMillis()
            val migrationValues = ContentValues().apply {
                put(COLUMN_ACCOUNT_CATEGORY_ID, Category.DEFAULT_CATEGORY_ID)
                put(COLUMN_ACCOUNT_UPDATED_AT, updatedAt)
            }

            db.update(
                TABLE_ACCOUNTS,
                migrationValues,
                "$COLUMN_ACCOUNT_CATEGORY_ID = ?",
                arrayOf(categoryId)
            )

            db.delete(
                TABLE_CATEGORIES,
                "$COLUMN_CATEGORY_ID = ?",
                arrayOf(categoryId)
            )

            db.setTransactionSuccessful()
            migratedCount
        } finally {
            db.endTransaction()
        }
    }

    private fun insertAccount(account: Account, db: SQLiteDatabase) {
        db.insertWithOnConflict(
            TABLE_ACCOUNTS,
            null,
            account.toContentValues(),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    private fun insertCategory(category: Category, db: SQLiteDatabase) {
        db.insertWithOnConflict(
            TABLE_CATEGORIES,
            null,
            category.toContentValues(),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    private fun insertDefaultCategory(db: SQLiteDatabase) {
        insertCategory(Category.createDefault(), db)
    }

    private fun insertDefaultRemoteBackupConfig(db: SQLiteDatabase) {
        db.insertWithOnConflict(
            TABLE_REMOTE_BACKUP_CONFIG,
            null,
            RemoteBackupConfig().toContentValues(),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    private fun countRows(
        db: SQLiteDatabase,
        table: String,
        selection: String? = null,
        selectionArgs: Array<String>? = null
    ): Int {
        val cursor = db.query(table, arrayOf("COUNT(*)"), selection, selectionArgs, null, null, null)
        return cursor.use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    private fun android.database.Cursor.toAccount(): Account {
        return Account(
            id = getString(getColumnIndexOrThrow(COLUMN_ACCOUNT_ID)),
            title = getString(getColumnIndexOrThrow(COLUMN_ACCOUNT_TITLE)),
            username = getString(getColumnIndexOrThrow(COLUMN_ACCOUNT_USERNAME)),
            password = getString(getColumnIndexOrThrow(COLUMN_ACCOUNT_PASSWORD)),
            website = getString(getColumnIndexOrThrow(COLUMN_ACCOUNT_WEBSITE)),
            notes = getString(getColumnIndexOrThrow(COLUMN_ACCOUNT_NOTES)),
            categoryId = getString(getColumnIndexOrThrow(COLUMN_ACCOUNT_CATEGORY_ID)),
            createdAt = getLong(getColumnIndexOrThrow(COLUMN_ACCOUNT_CREATED_AT)),
            updatedAt = getLong(getColumnIndexOrThrow(COLUMN_ACCOUNT_UPDATED_AT))
        )
    }

    private fun android.database.Cursor.toCategory(): Category {
        return Category(
            id = getString(getColumnIndexOrThrow(COLUMN_CATEGORY_ID)),
            name = getString(getColumnIndexOrThrow(COLUMN_CATEGORY_NAME)),
            isDefault = getInt(getColumnIndexOrThrow(COLUMN_CATEGORY_IS_DEFAULT)) == 1
        )
    }

    private fun Account.toContentValues(): ContentValues {
        return ContentValues().apply {
            put(COLUMN_ACCOUNT_ID, id)
            put(COLUMN_ACCOUNT_TITLE, title)
            put(COLUMN_ACCOUNT_USERNAME, username)
            put(COLUMN_ACCOUNT_PASSWORD, password)
            put(COLUMN_ACCOUNT_WEBSITE, website)
            put(COLUMN_ACCOUNT_NOTES, notes)
            put(COLUMN_ACCOUNT_CATEGORY_ID, categoryId)
            put(COLUMN_ACCOUNT_CREATED_AT, createdAt)
            put(COLUMN_ACCOUNT_UPDATED_AT, updatedAt)
        }
    }

    private fun Category.toContentValues(): ContentValues {
        return ContentValues().apply {
            put(COLUMN_CATEGORY_ID, id)
            put(COLUMN_CATEGORY_NAME, name)
            put(COLUMN_CATEGORY_IS_DEFAULT, if (isDefault) 1 else 0)
        }
    }

    private fun RemoteBackupConfig.toContentValues(): ContentValues {
        return ContentValues().apply {
            put(COLUMN_REMOTE_CONFIG_ID, REMOTE_CONFIG_SINGLETON_ID)
            put(COLUMN_REMOTE_HOST, host)
            put(COLUMN_REMOTE_PORT, port)
            put(COLUMN_REMOTE_USERNAME, username)
            put(COLUMN_REMOTE_PASSWORD, password)
            put(COLUMN_REMOTE_DIRECTORY, remoteDirectory)
            put(COLUMN_REMOTE_FILE_NAME, fileName)
            put(COLUMN_REMOTE_WEBDAV_USE_HTTPS, if (webDavUseHttps) 1 else 0)
        }
    }

    companion object {
        const val DATABASE_NAME = "password_manager.db"
        const val DATABASE_VERSION = 2

        const val TABLE_ACCOUNTS = "accounts"
        const val TABLE_CATEGORIES = "categories"
        const val TABLE_REMOTE_BACKUP_CONFIG = "remote_backup_config"

        const val COLUMN_ACCOUNT_ID = "id"
        const val COLUMN_ACCOUNT_TITLE = "title"
        const val COLUMN_ACCOUNT_USERNAME = "username"
        const val COLUMN_ACCOUNT_PASSWORD = "password"
        const val COLUMN_ACCOUNT_WEBSITE = "website"
        const val COLUMN_ACCOUNT_NOTES = "notes"
        const val COLUMN_ACCOUNT_CATEGORY_ID = "category_id"
        const val COLUMN_ACCOUNT_CREATED_AT = "created_at"
        const val COLUMN_ACCOUNT_UPDATED_AT = "updated_at"

        const val COLUMN_CATEGORY_ID = "id"
        const val COLUMN_CATEGORY_NAME = "name"
        const val COLUMN_CATEGORY_IS_DEFAULT = "is_default"

        const val COLUMN_REMOTE_CONFIG_ID = "id"
        const val COLUMN_REMOTE_HOST = "host"
        const val COLUMN_REMOTE_PORT = "port"
        const val COLUMN_REMOTE_USERNAME = "username"
        const val COLUMN_REMOTE_PASSWORD = "password"
        const val COLUMN_REMOTE_DIRECTORY = "remote_directory"
        const val COLUMN_REMOTE_FILE_NAME = "file_name"
        const val COLUMN_REMOTE_WEBDAV_USE_HTTPS = "webdav_use_https"

        private const val REMOTE_CONFIG_SINGLETON_ID = 1
    }
}
