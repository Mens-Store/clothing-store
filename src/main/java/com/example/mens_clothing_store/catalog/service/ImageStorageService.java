package com.example.mens_clothing_store.catalog.service;

import com.example.mens_clothing_store.common.exception.ImageStorageException;
import com.example.mens_clothing_store.common.exception.InvalidImageException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@Service
public class ImageStorageService {

    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024;

    private static final long MAX_PIXELS = 40_000_000L;

    private final Path uploadDirectory;

    public ImageStorageService(
            @Value("${app.storage.upload-dir}") String uploadDir
    ) {
        this.uploadDirectory = Paths.get(uploadDir)
                .toAbsolutePath()
                .normalize();

        try {
            Files.createDirectories(uploadDirectory);
        } catch (IOException e) {
            throw new ImageStorageException(
                    "Could not initialize image storage: "+ e
            );
        }
    }

    public String saveImage(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new InvalidImageException("Image is empty");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new InvalidImageException(
                    "Image size must not exceed 10 MB"
            );
        }

        String extension = validateImage(file);

        String fileName = UUID.randomUUID() + "." + extension;

        Path targetDirectory = uploadDirectory.resolve("products");

        Path targetFile = targetDirectory.resolve(fileName).normalize();

        try {
            Files.createDirectories(targetDirectory);

            if (!targetFile.startsWith(uploadDirectory)) {
                throw new InvalidImageException("Invalid file path");
            }

            Files.write(
                    targetFile,
                    file.getBytes(),
                    StandardOpenOption.CREATE_NEW
            );

            return "products/" + fileName;

        } catch (IOException e) {
            throw new ImageStorageException(
                    "Could not save image: " + e
            );
        }
    }

    private String validateImage(MultipartFile file) {

        try (ImageInputStream input = ImageIO.createImageInputStream(
                file.getInputStream()
        )) {

            if (input == null) {
                throw new InvalidImageException("Invalid image");
            }

            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);

            if (!readers.hasNext()) {
                throw new InvalidImageException(
                        "Unsupported image format"
                );
            }

            ImageReader reader = readers.next();

            try {
                reader.setInput(input);

                String format = reader.getFormatName()
                        .toLowerCase(Locale.ROOT);

                if (!format.equals("jpeg")
                        && !format.equals("jpg")
                        && !format.equals("png")) {
                    throw new InvalidImageException(
                            "Only JPEG and PNG images are supported"
                    );
                }

                int width = reader.getWidth(0);
                int height = reader.getHeight(0);

                if (width <= 0 || height <= 0
                        || (long) width * height > MAX_PIXELS) {
                    throw new InvalidImageException(
                            "Invalid image dimensions"
                    );
                }

                return format.equals("jpeg") ? "jpg" : "png";

            } finally {
                reader.dispose();
            }

        } catch (IOException e) {
            throw new InvalidImageException(
                    "Could not read image: " + e
            );
        }
    }

    public void deleteImage(String storageKey) {

        Path file = uploadDirectory.resolve(storageKey).normalize();

        if (!file.startsWith(uploadDirectory)) {
            throw new IllegalArgumentException("Invalid storage key");
        }

        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new ImageStorageException(
                    "Could not delete image: " + e
            );
        }
    }

    public String getImageUrl(String storageKey) {
        return "/uploads/" + storageKey;
    }
}