package com.termux.terminal;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sesi terminal: emulator yang tersambung ke aliran luar (di Reel Master: kanal SSH).
 * <p>
 * Diturunkan dari TerminalSession milik termux-app (Apache-2.0). Proses lokal, PTY, dan JNI dibuang:
 * keluaran dari luar disuapkan lewat {@link #terima}, ketikan dan jawaban emulator keluar lewat {@link Saluran}.
 * Semua kerja emulator dan callback terjadi di thread utama.
 */
public final class TerminalSession extends TerminalOutput {

    /** Tujuan keluaran terminal. Dipanggil dari thread utama, jadi tidak boleh memblokir. */
    public interface Saluran {
        /** [data] adalah salinan, boleh disimpan. */
        void kirim(byte[] data);

        void ukuran(int kolom, int baris, int lebarPx, int tinggiPx);
    }

    private static final int MSG_NEW_INPUT = 1;

    TerminalEmulator mEmulator;

    /** Ditulis thread pembaca, dibaca thread utama. */
    private final ByteQueue mProcessToTerminalIOQueue = new ByteQueue(64 * 1024);
    /** Apakah {@link #MSG_NEW_INPUT} sudah antre di thread utama. */
    private final AtomicBoolean mNewInputMessagePending = new AtomicBoolean();
    /** Buffer to write translate code points into utf8. */
    private final byte[] mUtf8InputBuffer = new byte[5];

    private final Saluran mSaluran;
    private final Integer mTranscriptRows;
    private TerminalSessionClient mClient;
    private final Handler mMainThreadHandler = new MainThreadHandler(Looper.getMainLooper());

    public TerminalSession(Saluran saluran, Integer transcriptRows, TerminalSessionClient client) {
        mSaluran = saluran;
        mTranscriptRows = transcriptRows;
        mClient = client;
    }

    public void updateTerminalSessionClient(TerminalSessionClient client) {
        mClient = client;
        if (mEmulator != null) mEmulator.updateTerminalSessionClient(client);
    }

    /** Buat atau ubah ukuran emulator, lalu teruskan ukurannya ke sisi seberang. */
    public void updateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mEmulator == null) {
            mEmulator = new TerminalEmulator(this, columns, rows, cellWidthPixels, cellHeightPixels, mTranscriptRows, mClient);
        } else {
            mEmulator.resize(columns, rows, cellWidthPixels, cellHeightPixels);
        }
        mSaluran.ukuran(columns, rows, columns * cellWidthPixels, rows * cellHeightPixels);
    }

    /**
     * Keluaran dari sisi seberang. Menunggu bila antrean penuh, jadi panggil dari thread latar
     * (dari thread utama hanya untuk data kecil). Mengembalikan false bila sesi sudah ditutup.
     */
    public boolean terima(byte[] data, int offset, int count) {
        if (count <= 0) return true;
        if (!mProcessToTerminalIOQueue.write(data, offset, count)) return false;
        if (mNewInputMessagePending.compareAndSet(false, true) && !mMainThreadHandler.sendEmptyMessage(MSG_NEW_INPUT)) {
            mNewInputMessagePending.set(false);
        }
        return true;
    }

    /** Buang sesi: thread yang sedang menunggu di {@link #terima} dilepas. */
    public void tutup() {
        mProcessToTerminalIOQueue.close();
    }

    public String getTitle() {
        return (mEmulator == null) ? null : mEmulator.getTitle();
    }

    @Override
    public void write(byte[] data, int offset, int count) {
        if (count <= 0) return;
        byte[] salinan = new byte[count];
        System.arraycopy(data, offset, salinan, 0, count);
        mSaluran.kirim(salinan);
    }

    /** Write the Unicode code point to the terminal encoded in UTF-8. */
    public void writeCodePoint(boolean prependEscape, int codePoint) {
        if (codePoint > 1114111 || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
            // 1114111 (= 2**16 + 1024**2 - 1) is the highest code point, [0xD800,0xDFFF] is the surrogate range.
            throw new IllegalArgumentException("Invalid code point: " + codePoint);
        }

        int bufferPosition = 0;
        if (prependEscape) mUtf8InputBuffer[bufferPosition++] = 27;

        if (codePoint <= /* 7 bits */0b1111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) codePoint;
        } else if (codePoint <= /* 11 bits */0b11111111111) {
            /* 110xxxxx leading byte with leading 5 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11000000 | (codePoint >> 6));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else if (codePoint <= /* 16 bits */0b1111111111111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11100000 | (codePoint >> 12));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else {
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11110000 | (codePoint >> 18));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 12) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        }
        write(mUtf8InputBuffer, 0, bufferPosition);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    /** Reset state for terminal emulator state. */
    public void reset() {
        if (mEmulator == null) return;
        mEmulator.reset();
        mClient.onTextChanged(this);
    }

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mClient.onTitleChanged(this);
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        mClient.onCopyTextToClipboard(this, text);
    }

    @Override
    public void onPasteTextFromClipboard() {
        mClient.onPasteTextFromClipboard(this);
    }

    @Override
    public void onBell() {
        mClient.onBell(this);
    }

    @Override
    public void onColorsChanged() {
        mClient.onColorsChanged(this);
    }

    private final class MainThreadHandler extends Handler {

        private final byte[] mReceiveBuffer = new byte[64 * 1024];

        MainThreadHandler(Looper looper) {
            super(looper);
        }

        @Override
        public void handleMessage(Message msg) {
            // Reset dulu, supaya data yang datang sesudah antrean dikuras bisa menjadwalkan lagi.
            mNewInputMessagePending.set(false);
            int bytesRead = mProcessToTerminalIOQueue.read(mReceiveBuffer, false);
            if (bytesRead > 0 && mEmulator != null) {
                mEmulator.append(mReceiveBuffer, bytesRead);
                mClient.onTextChanged(TerminalSession.this);
            }
        }
    }

}
