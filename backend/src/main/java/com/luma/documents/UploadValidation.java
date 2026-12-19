package com.luma.documents;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import com.luma.auth.AccountProblem;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

record UploadValidation(String name, String format, byte[] bytes, String checksum) {
    static UploadValidation validate(MultipartFile file, int limit) {
        String name = title(file.getOriginalFilename());
        String lower = name.toLowerCase(Locale.ROOT);
        boolean pdf = lower.endsWith(".pdf");
        String mime = file.getContentType();
        if ((!pdf && !lower.endsWith(".txt")) || name.length() <= 4
                || mime != null && !mime.equalsIgnoreCase("application/octet-stream")
                && !mime.split(";")[0].equalsIgnoreCase(pdf ? "application/pdf" : "text/plain")) {
            throw invalid("Choose a PDF or UTF-8 text file with a matching file type.");
        }
        if (file.isEmpty()) throw invalid("This file is empty.");
        if (file.getSize() > limit) throw new AccountProblem(HttpStatus.PAYLOAD_TOO_LARGE, "File too large.");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException error) {
            throw invalid("Unable to read this upload.");
        }
        boolean signature = new String(bytes, 0, Math.min(5, bytes.length), StandardCharsets.US_ASCII).equals("%PDF-");
        if (pdf != signature) throw invalid("The file contents do not match its extension.");
        if (!pdf) decode(bytes);
        return new UploadValidation(name, pdf ? "PDF" : "TXT", bytes, digest(bytes));
    }

    static String title(String input) {
        if (input == null || input.isBlank() || input.length() > 255 || input.strip().matches("\\.{1,2}")
                || input.contains("/") || input.contains("\\") || input.codePoints().anyMatch(
                c -> Character.isISOControl(c) || c >= 0x202a && c <= 0x202e || c >= 0x2066 && c <= 0x2069)) {
            throw invalid("Use a plain name without path separators or control characters.");
        }
        return input.strip();
    }

    static String decode(byte[] bytes) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.startsWith("\ufeff")) text = text.substring(1);
            if (text.isBlank() || text.codePoints().anyMatch(c ->
                    Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')) {
                throw invalid("Choose a nonempty UTF-8 plain text file.");
            }
            return text;
        } catch (CharacterCodingException error) {
            throw invalid("Text files must use UTF-8 encoding.");
        }
    }

    static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static AccountProblem invalid(String detail) {
        return new AccountProblem(HttpStatus.BAD_REQUEST, detail);
    }
}
