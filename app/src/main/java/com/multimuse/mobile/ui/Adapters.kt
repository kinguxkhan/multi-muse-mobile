package com.multimuse.mobile.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.multimuse.mobile.R
import com.multimuse.mobile.data.AccountSlot
import com.multimuse.mobile.data.PromptItem
import com.multimuse.mobile.databinding.ItemPromptCardBinding
import com.multimuse.mobile.databinding.ItemSlotCardBinding

class AccountsAdapter(
    private var slots: List<AccountSlot>,
    private var activeSlotId: Int,
    private val onOpen: (AccountSlot) -> Unit,
    private val onEdit: (AccountSlot) -> Unit,
    private val onClear: (AccountSlot) -> Unit
) : RecyclerView.Adapter<AccountsAdapter.SlotVH>() {

    inner class SlotVH(val binding: ItemSlotCardBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlotVH {
        val binding = ItemSlotCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return SlotVH(binding)
    }

    override fun onBindViewHolder(holder: SlotVH, position: Int) {
        val slot = slots[position]
        val ctx = holder.itemView.context
        val isActive = slot.id == activeSlotId

        with(holder.binding) {
            tvSlotBadge.text = slot.id.toString()
            tvSlotBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(parseColorSafe(slot.colorHex))
            }

            tvSlotName.text = slot.name
            tvSlotUrl.text = Uri.parse(slot.url).host ?: slot.url

            cardSlot.strokeColor = if (isActive) {
                ContextCompat.getColor(ctx, R.color.mm_ink)
            } else {
                ContextCompat.getColor(ctx, R.color.mm_border)
            }
            cardSlot.strokeWidth = if (isActive) 3 else 2

            val statusText = when {
                isActive -> ctx.getString(R.string.status_active)
                slot.hasSession -> ctx.getString(R.string.status_ready)
                else -> ctx.getString(R.string.status_standby)
            }
            tvSlotStatus.text = statusText
            tvSlotStatus.setTextColor(
                when {
                    isActive -> ContextCompat.getColor(ctx, R.color.mm_emerald_text)
                    slot.hasSession -> ContextCompat.getColor(ctx, R.color.mm_sky)
                    else -> ContextCompat.getColor(ctx, R.color.mm_ink_muted)
                }
            )
            tvSlotStatus.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(
                    when {
                        isActive -> ContextCompat.getColor(ctx, R.color.mm_emerald_bg)
                        slot.hasSession -> ContextCompat.getColor(ctx, R.color.mm_sky_bg)
                        else -> ContextCompat.getColor(ctx, R.color.mm_surface_subtle)
                    }
                )
            }

            root.setOnClickListener { onOpen(slot) }
            btnSlotOpen.setOnClickListener { onOpen(slot) }
            btnSlotEdit.setOnClickListener { onEdit(slot) }

            // #1 Magnetic button feel on Open button
            HighCraftMotion.attachMagnetic(btnSlotOpen, maxOffsetDp = 4f)

            // #4 Hold to confirm Clear Session
            HighCraftMotion.attachHoldToConfirm(
                container = btnSlotClearHold,
                fillBar = slotHoldFill,
                durationMs = 800L,
                onShortTap = {
                    Toast.makeText(ctx, ctx.getString(R.string.btn_clear_session) + " — hold to confirm", Toast.LENGTH_SHORT).show()
                },
                onConfirm = { onClear(slot) }
            )
        }
    }

    override fun getItemCount(): Int = slots.size

    fun updateData(newSlots: List<AccountSlot>, newActiveId: Int) {
        slots = newSlots
        activeSlotId = newActiveId
        notifyDataSetChanged()
    }

    private fun parseColorSafe(hex: String): Int =
        try { Color.parseColor(hex) } catch (_: Exception) { Color.parseColor("#0F172A") }
}

class PromptsAdapter(
    private var items: List<PromptItem>,
    private val categoryLabel: (String) -> String,
    private val onSend: (PromptItem) -> Unit,
    private val onCopy: (PromptItem) -> Unit,
    private val onEdit: (PromptItem) -> Unit,
    private val onDelete: (PromptItem) -> Unit,
    private val onLikeToggle: (PromptItem) -> Unit
) : RecyclerView.Adapter<PromptsAdapter.PromptVH>() {

    inner class PromptVH(val binding: ItemPromptCardBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PromptVH {
        val binding = ItemPromptCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PromptVH(binding)
    }

    override fun onBindViewHolder(holder: PromptVH, position: Int) {
        val item = items[position]
        with(holder.binding) {
            tvPromptCategory.text = categoryLabel(item.category)
            tvPromptTitle.text = item.title
            tvPromptBody.text = item.body

            // #10 Liquid Heart + count roll
            liquidHeartView.setLikedState(item.liked, animate = false)
            tvLikeCount.text = item.likes.toString()
            tvLikeCount.setTextColor(
                Color.parseColor(if (item.liked) "#E11D48" else "#475569")
            )
            btnPromptLike.setOnClickListener {
                item.liked = !item.liked
                item.likes = (item.likes + if (item.liked) 1 else -1).coerceAtLeast(0)
                liquidHeartView.setLikedState(item.liked, animate = true)
                tvLikeCount.animate().translationY(if (item.liked) -10f else 10f).alpha(0f)
                    .setDuration(90L).withEndAction {
                        tvLikeCount.text = item.likes.toString()
                        tvLikeCount.setTextColor(
                            Color.parseColor(if (item.liked) "#E11D48" else "#475569")
                        )
                        tvLikeCount.translationY = if (item.liked) 10f else -10f
                        tvLikeCount.animate().translationY(0f).alpha(1f).setDuration(140L).start()
                    }.start()
                onLikeToggle(item)
            }

            // #1 Magnetic Send button
            HighCraftMotion.attachMagnetic(btnPromptSend, maxOffsetDp = 4f)

            btnPromptSend.setOnClickListener { onSend(item) }
            btnPromptCopy.setOnClickListener { onCopy(item) }
            btnPromptEdit.setOnClickListener { onEdit(item) }
            btnPromptDelete.setOnClickListener { onDelete(item) }
        }
    }

    override fun getItemCount(): Int = items.size

    fun updateData(newItems: List<PromptItem>) {
        items = newItems
        notifyDataSetChanged()
    }
}
