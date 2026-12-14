package com.shivankkapoor.helmseek_backend.dto

/** A quick link, or a folder of them when [type] is "folder". Folders have no url of their own. */
data class QuickLink(
    val url: String = "",
    val label: String = "",
    val type: String? = null,
    val children: List<QuickLink>? = null
)
