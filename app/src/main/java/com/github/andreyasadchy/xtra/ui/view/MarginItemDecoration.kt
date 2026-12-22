package com.github.andreyasadchy.xtra.ui.view

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MarginItemDecoration(private val sizeDp: Int, private val columnCount: Int) : RecyclerView.ItemDecoration() {

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val lp = view.layoutParams as? GridLayoutManager.LayoutParams
        val position = parent.getChildAdapterPosition(view)
        with(outRect) {
            if (lp != null && lp.spanSize >= columnCount) {
                top = 0
                right = 0
                bottom = 0
            } else if (lp != null) {
                if (position >= columnCount) {
                    top = sizeDp
                }
                if (lp.spanIndex + lp.spanSize < columnCount) {
                    right = sizeDp
                }
                bottom = sizeDp
            } else {
                if (position >= columnCount) {
                    top = sizeDp
                }
                if ((position + 1) % columnCount != 0) {
                    right = sizeDp
                }
                bottom = sizeDp
            }
        }
    }
}