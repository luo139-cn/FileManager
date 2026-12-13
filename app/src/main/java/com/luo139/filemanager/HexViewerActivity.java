package com.luo139.filemanager;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.RandomAccessFile;

/** 十六进制查看器：分页读取，offset + hex + ASCII */
public class HexViewerActivity extends Activity {

    private static final int BYTES_PER_PAGE = 4096;
    private static final int BYTES_PER_LINE = 16;

    private File file;
    private long fileSize, page;
    private TextView tvHex, tvInfo;
    private Button btnPrev, btnNext;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeHelper.apply(this);
        setContentView(R.layout.activity_hex);

        String path = getIntent().getStringExtra("path");
        file = new File(path == null ? "" : path);
        fileSize = file.length();
        long pages = Math.max(1, (fileSize + BYTES_PER_PAGE - 1) / BYTES_PER_PAGE);

        tvHex = findViewById(R.id.hex_text);
        tvInfo = findViewById(R.id.hex_info);
        btnPrev = findViewById(R.id.hex_prev);
        btnNext = findViewById(R.id.hex_next);

        btnPrev.setOnClickListener(v -> { if (page > 0) { page--; render(); } });
        btnNext.setOnClickListener(v -> { if (page < pages - 1) { page++; render(); } });
        findViewById(R.id.hex_back).setOnClickListener(v -> finish());

        render();
    }

    private void render() {
        long offset = page * BYTES_PER_PAGE;
        int len = (int) Math.min(BYTES_PER_PAGE, fileSize - offset);
        if (len <= 0) { tvHex.setText("(空文件)"); return; }

        byte[] buf = new byte[len];
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            raf.seek(offset);
            raf.readFully(buf);
        } catch (Exception e) {
            Toast.makeText(this, "读取失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return;
        }

        boolean dark = isDark();
        int offsetColor = dark ? 0xFF64B5F6 : 0xFF1565C0;
        int hexColor = dark ? 0xFFE0E0E0 : 0xFF212121;
        int asciiColor = dark ? 0xFF81C784 : 0xFF2E7D32;

        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i < len; i += BYTES_PER_LINE) {
            int start = sb.length();
            sb.append(String.format("%08X  ", offset + i));
            sb.setSpan(new ForegroundColorSpan(offsetColor), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            int hexStart = sb.length();
            for (int j = 0; j < BYTES_PER_LINE; j++) {
                if (i + j < len) sb.append(String.format("%02X ", buf[i + j]));
                else sb.append("   ");
                if (j == 7) sb.append(" ");
            }
            sb.setSpan(new ForegroundColorSpan(hexColor), hexStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            int asciiStart = sb.length();
            sb.append(" |");
            for (int j = 0; j < BYTES_PER_LINE && i + j < len; j++) {
                int b = buf[i + j] & 0xFF;
                sb.append((b >= 32 && b < 127) ? (char) b : '.');
            }
            sb.append("|\n");
            sb.setSpan(new ForegroundColorSpan(asciiColor), asciiStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        sb.setSpan(new TypefaceSpan("monospace"), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tvHex.setText(sb);

        long pages = Math.max(1, (fileSize + BYTES_PER_PAGE - 1) / BYTES_PER_PAGE);
        tvInfo.setText("第 " + (page + 1) + " / " + pages + " 页  ·  偏移 " + String.format("%08X", offset)
                + "  ·  " + FileOps.formatSize(fileSize));
        btnPrev.setEnabled(page > 0);
        btnNext.setEnabled(page < pages - 1);
    }

    private boolean isDark() {
        int ui = getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return ui == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}
