package com.fdrledger.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadValidatorTest {

    private final UploadValidator validator = new UploadValidator();

    @Test
    void acceptsValidPdfPngAndJpegMagicBytes() {
        assertThat(validator.validate("%PDF-1.4 sample".getBytes(), 1024))
                .isEqualTo(UploadValidator.FileType.PDF);
        assertThat(validator.validate(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1}, 1024))
                .isEqualTo(UploadValidator.FileType.PNG);
        assertThat(validator.validate(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}, 1024))
                .isEqualTo(UploadValidator.FileType.JPEG);
    }

    @Test
    void rejectsExeOrOversizedFiles() {
        assertThatThrownBy(() -> validator.validate("MZ-fake-exe".getBytes(), 1024))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> validator.validate("%PDF-1.4".getBytes(), 4))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
