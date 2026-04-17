package com.example.myapplication.data

data class Category(
    val id: String,
    val name: String,
    val isDefault: Boolean = false
) {
    companion object {
        const val DEFAULT_CATEGORY_ID = "default"

        fun createDefault(): Category {
            return Category(
                id = DEFAULT_CATEGORY_ID,
                name = "默认分类",
                isDefault = true
            )
        }

        fun create(name: String): Category {
            return Category(
                id = java.util.UUID.randomUUID().toString(),
                name = name,
                isDefault = false
            )
        }
    }
}
