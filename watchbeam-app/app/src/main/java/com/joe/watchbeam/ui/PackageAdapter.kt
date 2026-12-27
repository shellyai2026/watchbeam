package com.joe.watchbeam.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.joe.watchbeam.adb.WatchPackageInfo
import com.joe.watchbeam.databinding.ItemWatchPackageBinding

class PackageAdapter(
    private val onApplyWatchFace: (WatchPackageInfo) -> Unit,
    private val onBackupApk: (WatchPackageInfo) -> Unit,
    private val onUninstall: (WatchPackageInfo) -> Unit
) : RecyclerView.Adapter<PackageAdapter.ViewHolder>() {

    private val items = mutableListOf<WatchPackageInfo>()

    fun submitList(newItems: List<WatchPackageInfo>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemWatchPackageBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(private val b: ItemWatchPackageBinding) :
        RecyclerView.ViewHolder(b.root) {

        fun bind(item: WatchPackageInfo) {
            b.tvPackageLabel.text = item.displayLabel
            b.tvPackageName.text = item.packageName
            if (item.isWatchFaceCandidate) {
                b.tvPackageTag.visibility = View.VISIBLE
                b.tvPackageTag.text = "Watch Face"
                b.btnItemApply.visibility = View.VISIBLE
                b.btnItemApply.setOnClickListener { onApplyWatchFace(item) }
            } else {
                b.tvPackageTag.visibility = View.GONE
                b.btnItemApply.visibility = View.GONE
            }
            b.btnItemBackup.visibility = if (!item.apkPath.isNullOrBlank()) View.VISIBLE else View.GONE
            b.btnItemBackup.setOnClickListener { onBackupApk(item) }
            b.btnItemUninstall.setOnClickListener { onUninstall(item) }
        }
    }
}
