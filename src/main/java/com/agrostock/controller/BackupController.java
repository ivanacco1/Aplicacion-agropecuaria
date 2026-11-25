package com.agrostock.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/backup")
public class BackupController {

    private static final Logger log = LoggerFactory.getLogger(BackupController.class);

    private final JdbcClient jdbcClient;
    private final String datasourceUrl;
    private final boolean backupEnabled;

    public BackupController() {
        this(null, "jdbc:sqlite:ganaderia.db", true);
    }

    @Autowired
    public BackupController(
            JdbcClient jdbcClient,
            @Value("${spring.datasource.url:jdbc:sqlite:ganaderia.db}") String datasourceUrl,
            @Value("${security.backup-enabled:true}") boolean backupEnabled) {
        this.jdbcClient = jdbcClient;
        this.datasourceUrl = datasourceUrl;
        this.backupEnabled = backupEnabled;
    }

    @GetMapping
    public ResponseEntity<Resource> downloadDatabaseBackup() {
        if (!backupEnabled) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "La descarga directa de la base de datos está deshabilitada en este entorno.");
        }

        String filename = "respaldo_ganaderia_" + LocalDate.now() + ".db";

        if (jdbcClient != null && datasourceUrl != null && datasourceUrl.toLowerCase().startsWith("jdbc:sqlite:")) {
            try {
                Path tempFile = Files.createTempFile("agrostock_backup_", ".db");
                Files.deleteIfExists(tempFile);
                jdbcClient.sql("VACUUM INTO ?").param(tempFile.toAbsolutePath().toString()).update();
                long size = Files.size(tempFile);
                InputStream deletingStream = new FilterInputStream(Files.newInputStream(tempFile)) {
                    @Override
                    public void close() throws IOException {
                        try {
                            super.close();
                        } finally {
                            Files.deleteIfExists(tempFile);
                        }
                    }
                };
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .contentLength(size)
                        .body(new InputStreamResource(deletingStream));
            } catch (Exception e) {
                log.error("Error generando respaldo consistente con VACUUM INTO", e);
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error generando respaldo de base de datos");
            }
        }

        String dbPath = "ganaderia.db";
        if (datasourceUrl != null && datasourceUrl.toLowerCase().startsWith("jdbc:sqlite:")) {
            String stripped = datasourceUrl.substring("jdbc:sqlite:".length());
            int queryIdx = stripped.indexOf('?');
            if (queryIdx >= 0) stripped = stripped.substring(0, queryIdx);
            if (!stripped.isBlank() && !":memory:".equalsIgnoreCase(stripped)) {
                dbPath = stripped;
            }
        }

        File dbFile = new File(dbPath);
        if (!dbFile.exists() || !dbFile.canRead()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo de base de datos no encontrado");
        }

        Resource resource = new FileSystemResource(dbFile);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(dbFile.length())
                .body(resource);
    }
}
