package com.multimuse.mobile.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var activeSlotId: Int
        get() = prefs.getInt(KEY_ACTIVE_SLOT, 1).coerceIn(1, MAX_SLOTS)
        set(value) = prefs.edit().putInt(KEY_ACTIVE_SLOT, value.coerceIn(1, MAX_SLOTS)).apply()

    var keepAliveEnabled: Boolean
        get() = prefs.getBoolean(KEY_KEEP_ALIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_ALIVE, value).apply()

    fun loadSlots(): MutableList<AccountSlot> {
        val raw = prefs.getString(KEY_SLOTS, null)
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                val list = mutableListOf<AccountSlot>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    list.add(
                        AccountSlot(
                            id = obj.getInt("id"),
                            name = obj.optString("name", "Muse #${i + 1}"),
                            url = obj.optString("url", DEFAULT_URL),
                            colorHex = obj.optString("colorHex", SLOT_COLORS[i % SLOT_COLORS.size]),
                            hasSession = obj.optBoolean("hasSession", false)
                        )
                    )
                }
                if (list.size == MAX_SLOTS) return list
            } catch (_: Exception) {
                // Fall back to defaults if prefs were corrupted
            }
        }
        return defaultSlots().also { saveSlots(it) }
    }

    fun saveSlots(slots: List<AccountSlot>) {
        val arr = JSONArray()
        slots.forEach { slot ->
            arr.put(JSONObject().apply {
                put("id", slot.id)
                put("name", slot.name)
                put("url", slot.url)
                put("colorHex", slot.colorHex)
                put("hasSession", slot.hasSession)
            })
        }
        prefs.edit().putString(KEY_SLOTS, arr.toString()).apply()
    }

    fun loadPrompts(): MutableList<PromptItem> {
        val raw = prefs.getString(KEY_PROMPTS, null)
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                val list = mutableListOf<PromptItem>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    list.add(
                        PromptItem(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            title = obj.optString("title"),
                            category = obj.optString("category", "Writing"),
                            body = obj.optString("body"),
                            likes = obj.optInt("likes", 0),
                            liked = obj.optBoolean("liked", false)
                        )
                    )
                }
                return list
            } catch (_: Exception) {
                // Fall back to defaults
            }
        }
        return defaultPrompts().also { savePrompts(it) }
    }

    fun savePrompts(prompts: List<PromptItem>) {
        val arr = JSONArray()
        prompts.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("title", p.title)
                put("category", p.category)
                put("body", p.body)
                put("likes", p.likes)
                put("liked", p.liked)
            })
        }
        prefs.edit().putString(KEY_PROMPTS, arr.toString()).apply()
    }

    private fun defaultSlots(): MutableList<AccountSlot> = mutableListOf(
        AccountSlot(1, "Muse Primary", DEFAULT_URL, SLOT_COLORS[0], true),
        AccountSlot(2, "Client Studio", DEFAULT_URL, SLOT_COLORS[1], true),
        AccountSlot(3, "Content Lab", DEFAULT_URL, SLOT_COLORS[2], false),
        AccountSlot(4, "Dev Workspace", DEFAULT_URL, SLOT_COLORS[3], false),
        AccountSlot(5, "SEO & Copy", DEFAULT_URL, SLOT_COLORS[4], false),
        AccountSlot(6, "Research Desk", DEFAULT_URL, SLOT_COLORS[5], false),
        AccountSlot(7, "Social Hooks", DEFAULT_URL, SLOT_COLORS[6], false),
        AccountSlot(8, "Sandbox #8", DEFAULT_URL, SLOT_COLORS[7], false)
    )

    private fun defaultPrompts(): MutableList<PromptItem> = mutableListOf(
        PromptItem(
            UUID.randomUUID().toString(),
            "Viral Hook Generator",
            "Marketing",
            "Give me 10 crisp, curiosity-driven opening hooks for a short-form video about [TOPIC]. Keep each under 12 words and avoid clichés.",
            likes = 247,
            liked = false
        ),
        PromptItem(
            UUID.randomUUID().toString(),
            "Senior Code Reviewer",
            "Coding",
            "Review the code below for bugs, edge cases, performance bottlenecks, and readability. Return concise, prioritized fixes with snippets.",
            likes = 184,
            liked = true
        ),
        PromptItem(
            UUID.randomUUID().toString(),
            "Freelance Proposal Pitch",
            "Writing",
            "Write a persuasive, under-150-word client proposal for [PROJECT]. Open with their exact pain point, outline 3 clear deliverables, and end with a simple next step.",
            likes = 132,
            liked = false
        ),
        PromptItem(
            UUID.randomUUID().toString(),
            "Deep Research Brief",
            "Research",
            "Summarize [TOPIC] into an executive brief with: 1) Key thesis, 2) Top 5 verified facts, 3) Trade-offs or risks, and 4) Recommended action plan.",
            likes = 96,
            liked = false
        ),
        PromptItem(
            UUID.randomUUID().toString(),
            "Thread Repurposer",
            "Marketing",
            "Turn the following article into a punchy 7-post social thread with strong pacing, practical takeaways, and a clear closing call-to-action.",
            likes = 74,
            liked = false
        ),
        PromptItem(
            UUID.randomUUID().toString(),
            "API Spec Architect",
            "Coding",
            "Design a clean REST API contract for [FEATURE] including endpoints, request/response JSON schemas, status codes, and validation rules.",
            likes = 61,
            liked = false
        )
    )

    companion object {
        const val MAX_SLOTS = 8
        const val DEFAULT_URL = "https://muse.ai"
        private const val PREFS_NAME = "multimuse_v21_prefs"
        private const val KEY_ACTIVE_SLOT = "active_slot_id"
        private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
        private const val KEY_SLOTS = "account_slots_json"
        private const val KEY_PROMPTS = "prompt_library_json"

        val SLOT_COLORS = listOf(
            "#0F172A",
            "#0284C7",
            "#059669",
            "#D97706",
            "#4F46E5",
            "#DB2777",
            "#0D9488",
            "#475569"
        )
    }
}
