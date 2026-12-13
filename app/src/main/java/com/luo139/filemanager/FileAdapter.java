package com.luo139.filemanager;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class FileAdapter extends RecyclerView.Adapter<FileAdapter.ViewHolder> {

    private List<File> files = new ArrayList<>();
    private OnItemClickListener listener;
    private boolean selectionMode = false;
    private boolean compact = false;
    private float fontScale = 1f;
    private List<File> selected = new ArrayList<>();
    private SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    public interface OnItemClickListener {
        void onItemClick(File file, int position);
        void onItemLongClick(File file, int position);
    }

    public FileAdapter() { this(false); }

    public FileAdapter(boolean compact) {
        this.compact = compact;
    }

    public void setFontScale(float scale) {
        this.fontScale = scale;
        notifyDataSetChanged();
    }

    public void setCompact(boolean compact) {
        if (this.compact != compact) {
            this.compact = compact;
            notifyDataSetChanged();
        }
    }

    public void setListener(OnItemClickListener listener) { this.listener = listener; }

    public void setFiles(List<File> files) { this.files = files; notifyDataSetChanged(); }

    public void setSelectionMode(boolean mode) { this.selectionMode = mode; notifyDataSetChanged(); }

    public boolean isSelectionMode() { return selectionMode; }

    public List<File> getSelected() { return selected; }

    public void toggleSelected(File file) {
        if (selected.contains(file)) selected.remove(file);
        else selected.add(file);
        notifyDataSetChanged();
    }

    public void clearSelected() { selected.clear(); notifyDataSetChanged(); }

    public void selectAll() { selected.clear(); selected.addAll(files); notifyDataSetChanged(); }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_file, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        File f = files.get(position);
        holder.name.setText(f.getName());
        holder.icon.setImageResource(f.isDirectory() ? R.drawable.ic_folder : R.drawable.ic_file);

        if (compact) {
            // 双窗模式：小图标 + 单行信息，字体缩小
            holder.icon.getLayoutParams().width = 30;
            holder.icon.getLayoutParams().height = 30;
            holder.name.setTextSize(13 * fontScale);
            holder.info.setTextSize(10 * fontScale);
            if (f.isDirectory()) {
                File[] children = f.listFiles();
                holder.info.setText((children == null ? 0 : children.length) + " 项");
            } else {
                holder.info.setText(formatSize(f.length()));
            }
        } else {
            holder.icon.getLayoutParams().width = 40;
            holder.icon.getLayoutParams().height = 40;
            holder.name.setTextSize(15 * fontScale);
            holder.info.setTextSize(12 * fontScale);
            if (f.isDirectory()) {
                File[] children = f.listFiles();
                int count = children == null ? 0 : children.length;
                holder.info.setText(count + " 项  ·  " + df.format(new Date(f.lastModified())));
            } else {
                holder.info.setText(formatSize(f.length()) + "  ·  " + df.format(new Date(f.lastModified())));
            }
        }

        holder.checkBox.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        holder.checkBox.setChecked(selected.contains(f));
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onItemClick(f, position);
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (listener != null) listener.onItemLongClick(f, position);
            return true;
        });
    }

    @Override
    public int getItemCount() { return files.size(); }

    private String formatSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format(Locale.getDefault(), "%.1f KB", size / 1024.0);
        if (size < 1024 * 1024 * 1024) return String.format(Locale.getDefault(), "%.1f MB", size / 1048576.0);
        return String.format(Locale.getDefault(), "%.1f GB", size / 1073741824.0);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView icon;
        TextView name, info;
        CheckBox checkBox;
        ViewHolder(View v) {
            super(v);
            icon = v.findViewById(R.id.iv_icon);
            name = v.findViewById(R.id.tv_name);
            info = v.findViewById(R.id.tv_info);
            checkBox = v.findViewById(R.id.check_box);
        }
    }
}
