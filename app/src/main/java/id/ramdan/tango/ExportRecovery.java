package id.ramdan.tango;

import androidx.media3.transformer.ExportException;

import static androidx.media3.transformer.ExportException.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class ExportRecovery {
    enum Step { COPY, COMPATIBLE, STOP }

    private boolean copied;
    private boolean compatible;

    boolean compatible() { return compatible; }

    Step next(int code) {
        if (code == ERROR_CODE_IO_NO_PERMISSION || code == ERROR_CODE_IO_FILE_NOT_FOUND) return Step.STOP;
        if (code >= 2000 && code < 3000) {
            if (copied) return Step.STOP;
            copied = true;
            return Step.COPY;
        }
        if (!compatible) {
            compatible = true;
            return Step.COMPATIBLE;
        }
        return Step.STOP;
    }

    static String explain(ExportException error) {
        if (error.codecInfo != null && !error.codecInfo.isVideo)
            return "Suara video tidak dapat diproses. Coba matikan Sertakan suara.";
        return switch (error.errorCode) {
            case ERROR_CODE_IO_NO_PERMISSION, ERROR_CODE_IO_FILE_NOT_FOUND ->
                "Akses ke video terputus. Pilih kembali file dari penyimpanan perangkat.";
            case ERROR_CODE_DECODER_INIT_FAILED, ERROR_CODE_DECODING_FAILED, ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "Perangkat tidak dapat membaca format gambar video ini. Coba video MP4 dengan format H.264.";
            case ERROR_CODE_ENCODER_INIT_FAILED, ERROR_CODE_ENCODING_FAILED, ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ->
                "Perangkat tidak dapat merekam video dengan pengaturan ini. Coba resolusi 480p atau 720p.";
            case ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED ->
                "Perangkat tidak dapat memproses gambar. Coba gunakan video SDR dan resolusi yang lebih rendah.";
            case ERROR_CODE_AUDIO_PROCESSING_FAILED ->
                "Suara video tidak dapat diproses. Coba matikan Sertakan suara.";
            case ERROR_CODE_MUXING_FAILED, ERROR_CODE_MUXING_APPEND ->
                "File MP4 tidak dapat dibuat. Periksa ruang kosong di perangkat.";
            case ERROR_CODE_MUXING_TIMEOUT ->
                "Pemrosesan berhenti terlalu lama. Tutup aplikasi berat lalu coba lagi.";
            default -> error.errorCode >= 2000 && error.errorCode < 3000
                    ? "File tidak terbaca sampai akhir. Unduh video ke perangkat lalu pilih kembali."
                    : "Pemrosesan gagal setelah dicoba ulang. Pastikan video bisa diputar sampai selesai.";
        };
    }
}
