package com.fdrledger.domain.service;

/**
 * Validates uploaded files using magic-byte signatures (PDF, PNG, JPEG) and size limits.
 */
public class UploadValidator {

    private static final byte[] PDF_MAGIC = new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D}; // %PDF-
    private static final byte[] PNG_MAGIC = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG_MAGIC = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    public enum FileType {
        PDF(".pdf", "application/pdf"),
        PNG(".png", "image/png"),
        JPEG(".jpg", "image/jpeg");

        private final String extension;
        private final String contentType;

        FileType(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }

        public String extension() {
            return extension;
        }

        public String contentType() {
            return contentType;
        }
    }

    public FileType validate(byte[] bytes, long maxBytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Uploaded file is empty");
        }
        if (bytes.length > maxBytes) {
            throw new IllegalArgumentException("Uploaded file exceeds max allowed size of " + maxBytes + " bytes");
        }
        if (startsWith(bytes, PDF_MAGIC)) {
            return FileType.PDF;
        }
        if (startsWith(bytes, PNG_MAGIC)) {
            return FileType.PNG;
        }
        if (startsWith(bytes, JPEG_MAGIC)) {
            return FileType.JPEG;
        }
        throw new IllegalArgumentException("Unsupported file type; only PDF, PNG, and JPEG are allowed");
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
