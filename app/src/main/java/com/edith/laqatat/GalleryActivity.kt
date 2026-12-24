package com.edith.laqatat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class GalleryActivity : AppCompatActivity() {

    private lateinit var grid: GridView
    private lateinit var empty: TextView
    private var files: List<File> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gallery)
        grid = findViewById(R.id.grid)
        empty = findViewById(R.id.empty)
        reload()
    }

    private fun reload() {
        files = CaptureStore.list(this)
        empty.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        grid.adapter = PhotoAdapter(files)
        grid.setOnItemLongClickListener { _, _, position, _ ->
            confirmDelete(position)
            true
        }
    }

    private fun confirmDelete(position: Int) {
        val file = files.getOrNull(position) ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage(file.name)
            .setPositiveButton(R.string.delete) { _, _ ->
                CaptureStore.delete(file)
                reload()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private inner class PhotoAdapter(private val items: List<File>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: layoutInflater.inflate(R.layout.item_photo, parent, false)
            val thumb = view.findViewById<ImageView>(R.id.thumb)
            val file = items[position]
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bmp: Bitmap? = BitmapFactory.decodeFile(file.absolutePath, opts)
            thumb.setImageBitmap(bmp)
            return view
        }
    }
}
