package com.multimuse.mobile.data

data class AccountSlot(
    val id: Int,
    var name: String,
    var url: String,
    val colorHex: String,
    var hasSession: Boolean = false
) {
    val profileName: String
        get() = "muse_slot_$id"
}

data class PromptItem(
    val id: String,
    var title: String,
    var category: String,
    var body: String,
    var likes: Int = 0,
    var liked: Boolean = false
)

data class LanguageOption(
    val code: String,
    val nativeLabel: String,
    val isRtl: Boolean = false
)
