package com.example.myapplication.data

import java.util.UUID

data class Account(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val username: String = "",
    val password: String = "",
    val website: String = "",
    val notes: String = "",
    val category: Category = Category.OTHER,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    enum class Category(val displayName: String) {
        SOCIAL("社交"),
        EMAIL("邮箱"),
        FINANCE("金融"),
        SHOPPING("购物"),
        WORK("工作"),
        ENTERTAINMENT("娱乐"),
        OTHER("其他")
    }
}
