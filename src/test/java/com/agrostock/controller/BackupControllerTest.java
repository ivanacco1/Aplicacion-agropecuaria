package com.agrostock.controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.File;
import java.nio.file.Files;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BackupControllerTest {

    private MockMvc mockMvc;
    private File dbFile;
    private boolean createdByTest;

    @BeforeEach
    void setUp() throws Exception {
        dbFile = new File("ganaderia.db");
        if (!dbFile.exists()) {
            Files.writeString(dbFile.toPath(), "SQLite format 3\0");
            createdByTest = true;
        }
        BackupController controller = new BackupController();
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @AfterEach
    void tearDown() {
        if (createdByTest && dbFile != null && dbFile.exists()) {
            dbFile.delete();
        }
    }

    @Test
    @DisplayName("GET /api/backup debe descargar archivo de respaldo si la base de datos existe")
    void testDownloadDatabaseBackup() throws Exception {
        mockMvc.perform(get("/api/backup"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(header().exists("Content-Disposition"));
    }
}
