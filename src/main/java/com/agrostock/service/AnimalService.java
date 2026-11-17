package com.agrostock.service;

import com.agrostock.dto.AnimalCreate;
import com.agrostock.dto.AnimalWeighing;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class AnimalService {

    private final JdbcClient jdbcClient;

    public AnimalService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<Map<String, Object>> getAllAnimals(String query, String categoryId, String paddockId) {
        StringBuilder sql = new StringBuilder("""
            SELECT 
                a.id, a.tag_number, a.name, a.breed, a.gender, a.birth_date, a.weight_kg,
                a.status, a.rfid_chip, a.notes, a.created_at,
                lb.id as batch_id, lb.name as batch_name,
                lc.id as category_id, lc.name as category_name,
                COALESCE(p.id, pb.id) as paddock_id,
                COALESCE(p.name, pb.name) as paddock_name
            FROM individual_animals a
            LEFT JOIN livestock_batches lb ON a.batch_id = lb.id
            LEFT JOIN livestock_categories lc ON a.category_id = lc.id
            LEFT JOIN paddocks p ON a.paddock_id = p.id
            LEFT JOIN paddocks pb ON lb.paddock_id = pb.id
            WHERE 1=1
        """);

        List<Object> params = new ArrayList<>();

        if (query != null && !query.isBlank()) {
            sql.append(" AND (LOWER(a.tag_number) LIKE ? OR LOWER(COALESCE(a.name, '')) LIKE ? OR LOWER(a.breed) LIKE ?)");
            String qLike = "%" + query.trim().toLowerCase() + "%";
            params.add(qLike);
            params.add(qLike);
            params.add(qLike);
        }

        if (categoryId != null && !categoryId.isBlank()) {
            sql.append(" AND a.category_id = ?");
            params.add(categoryId);
        }

        if (paddockId != null && !paddockId.isBlank()) {
            sql.append(" AND (a.paddock_id = ? OR lb.paddock_id = ?)");
            params.add(paddockId);
            params.add(paddockId);
        }

        sql.append(" ORDER BY a.tag_number ASC");

        var clientQuery = jdbcClient.sql(sql.toString());
        for (int i = 0; i < params.size(); i++) {
            clientQuery.param(params.get(i));
        }

        List<Map<String, Object>> rows = clientQuery.query().listOfRows();
        LocalDate today = LocalDate.now();

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> animal = new HashMap<>(r);
            String batchId = (String) r.get("batch_id");

            if (batchId != null && !batchId.isBlank()) {
                Optional<Map<String, Object>> activeWithdrawal = jdbcClient.sql("""
                    SELECT he.withdrawal_end_date, s.name as medicine_name
                    FROM health_events he
                    JOIN supplies s ON he.supply_id = s.id
                    WHERE he.batch_id = ? AND he.withdrawal_end_date >= ?
                    ORDER BY he.withdrawal_end_date DESC
                    LIMIT 1
                """).params(batchId, today.toString()).query().listOfRows().stream().findFirst();

                if (activeWithdrawal.isPresent()) {
                    String endDateStr = (String) activeWithdrawal.get().get("withdrawal_end_date");
                    LocalDate endDate = LocalDate.parse(endDateStr);
                    long daysLeft = Math.max(0, ChronoUnit.DAYS.between(today, endDate) + 1);
                    animal.put("is_under_withdrawal", true);
                    animal.put("withdrawal_days_left", daysLeft);
                    animal.put("withdrawal_medicine", activeWithdrawal.get().get("medicine_name"));
                    animal.put("withdrawal_end_date", endDateStr);
                } else {
                    animal.put("is_under_withdrawal", false);
                    animal.put("withdrawal_days_left", 0);
                }
            } else {
                animal.put("is_under_withdrawal", false);
                animal.put("withdrawal_days_left", 0);
            }

            result.add(animal);
        }

        return result;
    }

    public Map<String, Object> getAnimalById(String idOrTag) {
        Optional<Map<String, Object>> animalOpt = jdbcClient.sql("""
            SELECT 
                a.id, a.tag_number, a.name, a.breed, a.gender, a.birth_date, a.weight_kg,
                a.status, a.rfid_chip, a.notes, a.created_at,
                lb.id as batch_id, lb.name as batch_name,
                lc.id as category_id, lc.name as category_name,
                COALESCE(p.id, pb.id) as paddock_id,
                COALESCE(p.name, pb.name) as paddock_name
            FROM individual_animals a
            LEFT JOIN livestock_batches lb ON a.batch_id = lb.id
            LEFT JOIN livestock_categories lc ON a.category_id = lc.id
            LEFT JOIN paddocks p ON a.paddock_id = p.id
            LEFT JOIN paddocks pb ON lb.paddock_id = pb.id
            WHERE a.id = ? OR a.tag_number = ?
            LIMIT 1
        """).params(idOrTag, idOrTag).query().listOfRows().stream().findFirst();

        if (animalOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado con ID/Caravana: " + idOrTag);
        }

        Map<String, Object> animal = new HashMap<>(animalOpt.get());
        String animalId = (String) animal.get("id");
        String batchId = (String) animal.get("batch_id");
        LocalDate today = LocalDate.now();

        // 1. Historial de Pesajes y Eventos individuales
        List<Map<String, Object>> events = jdbcClient.sql("""
            SELECT ae.*, s.name as supply_name
            FROM animal_events ae
            LEFT JOIN supplies s ON ae.supply_id = s.id
            WHERE ae.animal_id = ?
            ORDER BY ae.event_date DESC, ae.created_at DESC
        """).param(animalId).query().listOfRows();
        animal.put("events", events);

        // 2. Historial de Vacunación del Lote
        if (batchId != null) {
            List<Map<String, Object>> batchVaccines = jdbcClient.sql("""
                SELECT he.*, s.name as supply_name, s.unit_of_measure, s.withdrawal_days
                FROM health_events he
                JOIN supplies s ON he.supply_id = s.id
                WHERE he.batch_id = ?
                ORDER BY he.application_date DESC
            """).param(batchId).query().listOfRows();
            animal.put("batch_vaccines", batchVaccines);

            // Carencia activa
            Optional<Map<String, Object>> activeWithdrawal = jdbcClient.sql("""
                SELECT he.withdrawal_end_date, s.name as medicine_name
                FROM health_events he
                JOIN supplies s ON he.supply_id = s.id
                WHERE he.batch_id = ? AND he.withdrawal_end_date >= ?
                ORDER BY he.withdrawal_end_date DESC
                LIMIT 1
            """).params(batchId, today.toString()).query().listOfRows().stream().findFirst();

            if (activeWithdrawal.isPresent()) {
                String endDateStr = (String) activeWithdrawal.get().get("withdrawal_end_date");
                LocalDate endDate = LocalDate.parse(endDateStr);
                long daysLeft = Math.max(0, ChronoUnit.DAYS.between(today, endDate) + 1);
                animal.put("is_under_withdrawal", true);
                animal.put("withdrawal_days_left", daysLeft);
                animal.put("withdrawal_medicine", activeWithdrawal.get().get("medicine_name"));
                animal.put("withdrawal_end_date", endDateStr);
            } else {
                animal.put("is_under_withdrawal", false);
                animal.put("withdrawal_days_left", 0);
            }
        } else {
            animal.put("batch_vaccines", List.of());
            animal.put("is_under_withdrawal", false);
            animal.put("withdrawal_days_left", 0);
        }

        return animal;
    }

    public Map<String, Object> createAnimal(AnimalCreate dto) {
        if (dto.tag_number() == null || dto.tag_number().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El número de caravana es obligatorio");
        }

        // Verificar unicidad de caravana
        Optional<String> existing = jdbcClient.sql("SELECT id FROM individual_animals WHERE tag_number = ?")
                .param(dto.tag_number().trim())
                .query(String.class)
                .optional();

        if (existing.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un animal registrado con la caravana " + dto.tag_number());
        }

        String newId = UUID.randomUUID().toString();
        double weight = dto.weight_kg() != null ? dto.weight_kg() : 0.0;

        jdbcClient.sql("""
            INSERT INTO individual_animals (
                id, tag_number, batch_id, category_id, paddock_id, name,
                breed, gender, birth_date, weight_kg, status, rfid_chip, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'activo', ?, ?)
        """).params(
                newId,
                dto.tag_number().trim().toUpperCase(),
                dto.batch_id(),
                dto.category_id(),
                dto.paddock_id(),
                dto.name(),
                dto.breed() != null ? dto.breed() : "Aberdeen Angus",
                dto.gender() != null ? dto.gender() : "macho",
                dto.birth_date(),
                weight,
                dto.rfid_chip(),
                dto.notes()
        ).update();

        // Registrar primer pesaje si se especificó
        if (weight > 0) {
            jdbcClient.sql("""
                INSERT INTO animal_events (id, animal_id, event_type, weight_kg, description)
                VALUES (?, ?, 'pesaje', ?, 'Pesaje inicial al dar de alta la caravana')
            """).params(UUID.randomUUID().toString(), newId, weight).update();
        }

        return Map.of("id", newId, "status", "success", "tag_number", dto.tag_number().trim().toUpperCase());
    }

    public Map<String, Object> recordWeighing(String animalId, AnimalWeighing dto) {
        if (dto.weight_kg() == null || dto.weight_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El peso debe ser mayor a 0 kg");
        }

        // Actualizar en animal
        int updated = jdbcClient.sql("UPDATE individual_animals SET weight_kg = ?, updated_at = datetime('now', 'localtime') WHERE id = ?")
                .params(dto.weight_kg(), animalId)
                .update();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado");
        }

        String operator = dto.operator_name() != null ? dto.operator_name() : "Operario de Manga";
        String notes = dto.notes() != null && !dto.notes().isBlank() ? dto.notes() : "Pesaje registrado en control de manga";

        // Registrar en historial de eventos
        jdbcClient.sql("""
            INSERT INTO animal_events (id, animal_id, event_type, weight_kg, operator_name, description)
            VALUES (?, ?, 'pesaje', ?, ?, ?)
        """).params(UUID.randomUUID().toString(), animalId, dto.weight_kg(), operator, notes).update();

        return Map.of("status", "success", "new_weight", dto.weight_kg());
    }

    public Map<String, Object> deleteAnimal(String animalId) {
        int deleted = jdbcClient.sql("DELETE FROM individual_animals WHERE id = ?").param(animalId).update();
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado");
        }
        return Map.of("status", "success", "message", "Animal eliminado");
    }
}
