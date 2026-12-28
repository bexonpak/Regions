package io.github.bexonpak.regions.feature.regions

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import io.github.bexonpak.regions.R
import io.github.bexonpak.regions.databinding.ItemLocaleBinding
import java.util.Locale
import kotlinx.coroutines.launch

class LocaleListAdapter(
    private val inflater: LayoutInflater,
    private val coroutineScope: LifecycleCoroutineScope,
    private val onFavorite: (locale: Locale) -> Unit,
    private val onLocaleSelected: (locale: Locale) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>()  {

    private var localeList: Array<Locale> = emptyArray()
    private var favoriteSet: Set<Locale> = emptySet()

    fun submitLists(locales: Array<Locale>, favorites: Array<Locale>) {
        val previousLocales = localeList
        val previousFavorites = favoriteSet
        val nextFavorites = favorites.toSet()
        if (previousLocales.contentEquals(locales) && previousFavorites == nextFavorites) return

        // Keep existing row views attached during star changes so rapid taps are not lost.
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = previousLocales.size
            override fun getNewListSize(): Int = locales.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                previousLocales[oldItemPosition] == locales[newItemPosition]

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                (previousLocales[oldItemPosition] in previousFavorites) ==
                    (locales[newItemPosition] in nextFavorites)

            override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any = Unit
        })
        localeList = locales
        favoriteSet = nextFavorites
        diff.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return LocaleViewHolder(
            inflater.inflate(R.layout.item_locale, parent, false),
            coroutineScope,
            onLocaleSelected
        )
    }

    override fun getItemCount(): Int = localeList.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is LocaleViewHolder) {
            val isFavorite = localeList[position] in favoriteSet
            holder.bind(localeList[position], isFavorite, onFavorite)
        }
    }

    class LocaleViewHolder(
        itemView: View,
        private val coroutineScope: LifecycleCoroutineScope,
        private val onLocaleSelected: (locale: Locale) -> Unit,
    ) : RecyclerView.ViewHolder(itemView) {
        private val binding = ItemLocaleBinding.bind(itemView)
        private val defaultIconTint = binding.materialButton.iconTint

        fun bind(locale: Locale, isFavorite: Boolean, onFavorite: (locale: Locale) -> Unit) {
            binding.name.text = locale.displayName
            binding.code.text = locale.toString()
            binding.root.setOnClickListener {
                coroutineScope.launch {
                    onLocaleSelected(locale)
                }
            }
            binding.materialButton.setOnClickListener {
                onFavorite(locale)
            }
            binding.materialButton.isSelected = isFavorite
            binding.materialButton.icon = AppCompatResources.getDrawable(
                itemView.context,
                if (isFavorite) R.drawable.twotone_star_24_yellow else R.drawable.twotone_star_24
            )
            binding.materialButton.iconTint = if (isFavorite) {
                ColorStateList.valueOf(ContextCompat.getColor(itemView.context, R.color.yellow))
            } else {
                defaultIconTint
            }
        }

    }
}