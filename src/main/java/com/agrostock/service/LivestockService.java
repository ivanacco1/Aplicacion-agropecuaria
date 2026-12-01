package com.agrostock.service;

import com.agrostock.dto.BatchCreate;
import com.agrostock.dto.BatchMovementRequest;
import com.agrostock.dto.BatchReclassifyRequest;
import com.agrostock.dto.BatchUpdate;
import com.agrostock.dto.CategoryRequest;
import com.agrostock.dto.CollectiveWeighingRequest;
import com.agrostock.dto.PaddockCreate;
import com.agrostock.dto.PaddockGeometryUpdate;
import com.agrostock.dto.QuickCounterUpdate;
import com.agrostock.dto.WeaningRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
public class LivestockService {

    private final JdbcClient jdbcClient;

    public LivestockService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<Map<String, Object>> getAllBatches() {
        try {
            return jdbcClient.sql("""
                SELECT 
                    lb.id, lb.name, lb.head_count, lb.average_weight_kg, lb.updated_at,
                    COALESCE(lb.physiological_state, 'general') as physiological_state,
                    p.id as paddock_id, p.name as paddock_name,
                    lc.id as category_id, lc.name as category_name, lc.target_gender
                FROM livestock_batches lb
                JOIN paddocks p ON lb.paddock_id = p.id
                JOIN livestock_categories lc ON lb.category_id = lc.id
                ORDER BY p.name ASC, lb.name ASC
            """).query().listOfRows();
        } catch (Exception ex) {
            return jdbcClient.sql("""
                SELECT 
                    lb.id, lb.name, lb.head_count, lb.average_weight_kg, lb.updated_at,
                    'general' as physiological_state,
                    p.id as paddock_id, p.name as paddock_name,
                    lc.id as category_id, lc.name as category_name, lc.target_gender
                FROM livestock_batches lb
                JOIN paddocks p ON lb.paddock_id = p.id
                JOIN livestock_categories lc ON lb.category_id = lc.id
                ORDER BY p.name ASC, lb.name ASC
            """).query().listOfRows();
        }
    }

    public Map<String, Object> createBatch(BatchCreate b) {
        String newId = UUID.randomUUID().toString();
        String physState = (b.physiological_state() != null && !b.physiological_state().isBlank())
                ? b.physiological_state().trim().toLowerCase()
                : "general";
        double avgW = b.average_weight_kg() != null ? b.average_weight_kg() : 0.0;

        try {
            jdbcClient.sql("""
                INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg, physiological_state)
                VALUES (?, ?, ?, ?, ?, ?, ?)
            """).params(newId, b.paddock_id(), b.category_id(), b.name(), b.head_count(), avgW, physState)
                .update();
        } catch (Exception ex) {
            jdbcClient.sql("""
                INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg)
                VALUES (?, ?, ?, ?, ?, ?)
            """).params(newId, b.paddock_id(), b.category_id(), b.name(), b.head_count(), avgW)
                .update();
        }

        // Movimiento inicial en auditoría
        jdbcClient.sql("""
            INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, destination_paddock_id, notes)
            VALUES (?, ?, 'ingreso_compra', ?, ?, 'Alta manual de nuevo lote')
        """).params(UUID.randomUUID().toString(), newId, b.head_count(), b.paddock_id())
            .update();

        return Map.of("id", newId, "status", "success");
    }

    public Map<String, Object> updateBatch(String id, BatchUpdate b) {
        Optional<Map<String, Object>> existing = jdbcClient.sql("SELECT id, name FROM livestock_batches WHERE id = ?")
                .param(id)
                .query()
                .listOfRows()
                .stream().findFirst();

        if (existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }

        String physState = (b.physiological_state() != null && !b.physiological_state().isBlank())
                ? b.physiological_state().trim().toLowerCase()
                : "general";
        double avgW = b.average_weight_kg() != null ? b.average_weight_kg() : 0.0;

        try {
            jdbcClient.sql("""
                UPDATE livestock_batches 
                SET name = ?, paddock_id = ?, category_id = ?, head_count = ?, average_weight_kg = ?, physiological_state = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
            """).params(b.name(), b.paddock_id(), b.category_id(), b.head_count(), avgW, physState, id)
                .update();
        } catch (Exception ex) {
            jdbcClient.sql("""
                UPDATE livestock_batches 
                SET name = ?, paddock_id = ?, category_id = ?, head_count = ?, average_weight_kg = ?, updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
            """).params(b.name(), b.paddock_id(), b.category_id(), b.head_count(), avgW, id)
                .update();
        }

        return Map.of("id", id, "status", "success", "message", "Lote actualizado correctamente");
    }

    public Map<String, Object> deleteBatch(String id) {
        Optional<Map<String, Object>> existing = jdbcClient.sql("SELECT id, name, head_count, paddock_id FROM livestock_batches WHERE id = ?")
                .param(id)
                .query()
                .listOfRows()
                .stream().findFirst();

        if (existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }

        String batchName = (String) existing.get().get("name");

        // 1. Desvincular de remitos/guías
        jdbcClient.sql("UPDATE dispatch_notes SET batch_id = NULL WHERE batch_id = ?").param(id).update();

        // 2. Desvincular de animales individuales
        jdbcClient.sql("UPDATE individual_animals SET batch_id = NULL WHERE batch_id = ?").param(id).update();

        // 3. Eliminar eventos de sanidad asociados
        jdbcClient.sql("DELETE FROM health_events WHERE batch_id = ?").param(id).update();

        // 4. Eliminar movimientos asociados
        jdbcClient.sql("DELETE FROM livestock_movements WHERE batch_id = ?").param(id).update();

        // 5. Eliminar el lote
        jdbcClient.sql("DELETE FROM livestock_batches WHERE id = ?").param(id).update();

        return Map.of("id", id, "status", "success", "message", "Lote '" + batchName + "' eliminado correctamente");
    }

    public Map<String, Object> updateQuickCounter(QuickCounterUpdate q) {
        Optional<Map<String, Object>> batchOpt = jdbcClient.sql("SELECT head_count, paddock_id FROM livestock_batches WHERE id = ?")
                .param(q.batch_id())
                .query()
                .listOfRows()
                .stream().findFirst();

        if (batchOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }

        int currentCount = ((Number) batchOpt.get().get("head_count")).intValue();
        String paddockId = (String) batchOpt.get().get("paddock_id");
        int newCount = currentCount + q.delta();

        if (newCount < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El conteo de cabezas no puede ser negativo");
        }

        jdbcClient.sql("UPDATE livestock_batches SET head_count = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?")
                .params(newCount, q.batch_id())
                .update();

        String notes = q.notes() != null ? q.notes() : "Ajuste desde Modo Manga (" + (q.delta() > 0 ? "+" : "") + q.delta() + ")";
        jdbcClient.sql("""
            INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, destination_paddock_id, cause_reason, notes)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """).params(UUID.randomUUID().toString(), q.batch_id(), q.action_type(), q.delta(), paddockId, q.cause_reason(), notes)
            .update();

        return Map.of("batch_id", q.batch_id(), "new_count", newCount);
    }

    public Map<String, Object> recordCollectiveWeighing(String batchId, CollectiveWeighingRequest req) {
        if (req == null || req.total_weight_kg() == null || req.total_weight_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El peso total de báscula debe ser mayor a 0 kg");
        }

        Optional<Map<String, Object>> batchOpt = jdbcClient.sql("""
            SELECT id, name, head_count, average_weight_kg, paddock_id
            FROM livestock_batches WHERE id = ?
        """).param(batchId).query().listOfRows().stream().findFirst();

        if (batchOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }

        Map<String, Object> batch = batchOpt.get();
        int currentHeads = ((Number) batch.get("head_count")).intValue();
        double prevAvgWeight = batch.get("average_weight_kg") != null ? ((Number) batch.get("average_weight_kg")).doubleValue() : 0.0;
        String paddockId = java.util.Objects.toString(batch.get("paddock_id"), null);

        int headsWeighed = (req.head_count() != null && req.head_count() > 0) ? req.head_count() : currentHeads;
        if (headsWeighed <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad de cabezas pesadas debe ser mayor a 0");
        }

        double newAvgWeight = Math.round((req.total_weight_kg() / headsWeighed) * 10.0) / 10.0;

        jdbcClient.sql("""
            UPDATE livestock_batches
            SET average_weight_kg = ?, updated_at = CURRENT_TIMESTAMP
            WHERE id = ?
        """).params(newAvgWeight, batchId).update();

        String baseNote = String.format(Locale.US,
            "Pesada colectiva de báscula: %.1f kg / %d cab = %.1f kg/cab (anterior: %.1f kg/cab)",
            req.total_weight_kg(), headsWeighed, newAvgWeight, prevAvgWeight
        );
        String fullNotes = (req.notes() != null && !req.notes().isBlank()) ? baseNote + " — " + req.notes().trim() : baseNote;

        jdbcClient.sql("""
            INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, cause_reason, notes)
            VALUES (?, ?, 'pesaje_colectivo', ?, ?, 'Báscula colectiva', ?)
        """).params(UUID.randomUUID().toString(), batchId, headsWeighed, paddockId, fullNotes).update();

        return Map.of(
            "status", "success",
            "batch_id", batchId,
            "heads_weighed", headsWeighed,
            "total_weight_kg", req.total_weight_kg(),
            "previous_avg_weight_kg", prevAvgWeight,
            "new_avg_weight_kg", newAvgWeight
        );
    }

    @Transactional
    public Map<String, Object> processMovement(BatchMovementRequest m) {
        if (m.batch_id() == null || m.batch_id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar el lote para registrar el movimiento");
        }

        Optional<Map<String, Object>> batchOpt;
        try {
            batchOpt = jdbcClient.sql("""
                    SELECT head_count, paddock_id, category_id, name,
                           COALESCE(average_weight_kg, 0.0) as average_weight_kg,
                           COALESCE(physiological_state, 'general') as physiological_state
                    FROM livestock_batches WHERE id = ?
                    """)
                    .param(m.batch_id())
                    .query()
                    .listOfRows()
                    .stream().findFirst();
        } catch (Exception ex) {
            batchOpt = jdbcClient.sql("""
                    SELECT head_count, paddock_id, category_id, name,
                           COALESCE(average_weight_kg, 0.0) as average_weight_kg
                    FROM livestock_batches WHERE id = ?
                    """)
                    .param(m.batch_id())
                    .query()
                    .listOfRows()
                    .stream().findFirst();
        }

        if (batchOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }

        Map<String, Object> batchRow = batchOpt.get();
        int currentCount = ((Number) batchRow.get("head_count")).intValue();
        String currentPaddockId = java.util.Objects.toString(batchRow.get("paddock_id"), null);
        String categoryId = java.util.Objects.toString(batchRow.get("category_id"), null);
        String batchName = (String) batchRow.get("name");
        double avgWeight = batchRow.get("average_weight_kg") != null
                ? ((Number) batchRow.get("average_weight_kg")).doubleValue()
                : 0.0;
        String physState = batchRow.get("physiological_state") != null
                ? String.valueOf(batchRow.get("physiological_state"))
                : "general";

        if (m.quantity() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad debe ser mayor a 0");
        }

        if (List.of("muerte", "venta", "consumo_interno").contains(m.movement_type())) {
            if (m.quantity() > currentCount) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No puedes dar de baja más animales de los que hay en el lote");
            }
            int newCount = currentCount - m.quantity();
            jdbcClient.sql("UPDATE livestock_batches SET head_count = ? WHERE id = ?")
                    .params(newCount, m.batch_id())
                    .update();

            jdbcClient.sql("""
                INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, cause_reason, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?)
            """).params(UUID.randomUUID().toString(), m.batch_id(), m.movement_type(), -m.quantity(), currentPaddockId, m.cause_reason(), m.notes())
                .update();

        } else if ("nacimiento".equals(m.movement_type())) {
            int newCount = currentCount + m.quantity();
            jdbcClient.sql("UPDATE livestock_batches SET head_count = ? WHERE id = ?")
                    .params(newCount, m.batch_id())
                    .update();

            jdbcClient.sql("""
                INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, destination_paddock_id, notes)
                VALUES (?, ?, 'nacimiento', ?, ?, ?)
            """).params(UUID.randomUUID().toString(), m.batch_id(), m.quantity(), currentPaddockId, m.notes() != null ? m.notes() : "Nacimientos registrados")
                .update();

        } else if ("traslado_potrero".equals(m.movement_type())) {
            if (m.destination_paddock_id() == null || m.destination_paddock_id().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar el potrero de destino");
            }
            if (m.destination_paddock_id().equals(currentPaddockId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El potrero de destino debe ser diferente al actual");
            }
            Integer destExists = jdbcClient.sql("SELECT COUNT(*) FROM paddocks WHERE id = ?")
                    .param(m.destination_paddock_id())
                    .query(Integer.class)
                    .single();
            if (destExists == null || destExists == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Potrero de destino no encontrado");
            }

            if (m.quantity() >= currentCount) {
                jdbcClient.sql("UPDATE livestock_batches SET paddock_id = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?")
                        .params(m.destination_paddock_id(), m.batch_id())
                        .update();
                try {
                    jdbcClient.sql("UPDATE individual_animals SET paddock_id = ? WHERE batch_id = ?")
                            .params(m.destination_paddock_id(), m.batch_id())
                            .update();
                } catch (Exception ignored) {
                    // Compatibilidad con esquemas mínimos sin columna paddock_id en individual_animals
                }
            } else {
                jdbcClient.sql("UPDATE livestock_batches SET head_count = head_count - ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?")
                        .params(m.quantity(), m.batch_id())
                        .update();

                String subId = UUID.randomUUID().toString();
                try {
                    jdbcClient.sql("""
                        INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg, physiological_state)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                    """).params(subId, m.destination_paddock_id(), categoryId, batchName + " (Fracción)", m.quantity(), avgWeight, physState)
                        .update();
                } catch (Exception ex) {
                    jdbcClient.sql("""
                        INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg)
                        VALUES (?, ?, ?, ?, ?, ?)
                    """).params(subId, m.destination_paddock_id(), categoryId, batchName + " (Fracción)", m.quantity(), avgWeight)
                        .update();
                }
            }

            jdbcClient.sql("""
                INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, destination_paddock_id, notes)
                VALUES (?, ?, 'traslado_potrero', ?, ?, ?, ?)
            """).params(UUID.randomUUID().toString(), m.batch_id(), m.quantity(), currentPaddockId, m.destination_paddock_id(), m.notes())
                .update();

        } else if ("cambio_categoria".equals(m.movement_type())) {
            if (m.destination_category_id() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar la nueva categoría");
            }
            jdbcClient.sql("UPDATE livestock_batches SET category_id = ? WHERE id = ?")
                    .params(m.destination_category_id(), m.batch_id())
                    .update();

            jdbcClient.sql("""
                INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, notes)
                VALUES (?, ?, 'cambio_categoria', ?, ?)
            """).params(UUID.randomUUID().toString(), m.batch_id(), m.quantity(), m.notes() != null ? m.notes() : "Reclasificación biológica")
                .update();
        }

        return Map.of("status", "success", "message", "Movimiento registrado correctamente");
    }

    @Transactional
    public Map<String, Object> weanBatch(String motherBatchId, WeaningRequest req) {
        if (req == null || req.calf_count() == null || req.calf_count() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar una cantidad de terneros a destetar mayor a 0");
        }

        Optional<Map<String, Object>> motherOpt = jdbcClient.sql(
                "SELECT id, name, paddock_id, head_count FROM livestock_batches WHERE id = ?")
                .param(motherBatchId).query().listOfRows().stream().findFirst();
        if (motherOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote de madres no encontrado");
        }

        Map<String, Object> mother = motherOpt.get();
        String originPaddockId = java.util.Objects.toString(mother.get("paddock_id"), null);
        String targetPaddockId = (req.target_paddock_id() != null && !req.target_paddock_id().isBlank())
                ? req.target_paddock_id()
                : originPaddockId;

        String targetCategoryId = req.target_category_id();
        if (targetCategoryId == null || targetCategoryId.isBlank()) {
            targetCategoryId = jdbcClient.sql("SELECT id FROM livestock_categories WHERE LOWER(name) LIKE '%terner%' LIMIT 1")
                    .query(String.class).optional().orElse(null);
        }
        if (targetCategoryId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe seleccionar una categoría para el lote destetado");
        }

        String newBatchName = (req.new_batch_name() != null && !req.new_batch_name().isBlank())
                ? req.new_batch_name().trim()
                : "Destete — " + mother.get("name");
        double avgWeight = req.average_weight_kg() != null && req.average_weight_kg() > 0 ? req.average_weight_kg() : 165.0;

        String weanedBatchId = UUID.randomUUID().toString();
        try {
            jdbcClient.sql("""
                INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg, physiological_state)
                VALUES (?, ?, ?, ?, ?, ?, 'recria')
            """).params(weanedBatchId, targetPaddockId, targetCategoryId, newBatchName, req.calf_count(), avgWeight).update();
        } catch (Exception ex) {
            jdbcClient.sql("""
                INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg)
                VALUES (?, ?, ?, ?, ?, ?)
            """).params(weanedBatchId, targetPaddockId, targetCategoryId, newBatchName, req.calf_count(), avgWeight).update();
        }

        // Pasar estado fisiológico de las madres a vaca_seca
        try {
            jdbcClient.sql("UPDATE livestock_batches SET physiological_state = 'vaca_seca', updated_at = CURRENT_TIMESTAMP WHERE id = ?")
                    .param(motherBatchId).update();
        } catch (Exception ignored) {}

        // Reubicar caravanas de terneros si se especificaron
        if (req.calf_animal_ids() != null && !req.calf_animal_ids().isEmpty()) {
            for (String cid : req.calf_animal_ids()) {
                if (cid == null || cid.isBlank()) continue;
                try {
                    jdbcClient.sql("""
                        UPDATE individual_animals
                        SET batch_id = ?, paddock_id = ?, category_id = ?, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ? OR tag_number = ?
                    """).params(weanedBatchId, targetPaddockId, targetCategoryId, cid, cid).update();

                    jdbcClient.sql("""
                        INSERT INTO animal_events (id, animal_id, event_type, description)
                        VALUES (?, (SELECT id FROM individual_animals WHERE id = ? OR tag_number = ? LIMIT 1), 'destete', ?)
                    """).params(UUID.randomUUID().toString(), cid, cid,
                            "Destete hacia lote '" + newBatchName + "'").update();
                } catch (Exception ignored) {}
            }
        }

        String note = (req.notes() != null && !req.notes().isBlank())
                ? req.notes().trim()
                : "Destete guiado desde " + mother.get("name") + " (" + req.calf_count() + " terneros)";
        jdbcClient.sql("""
            INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, destination_paddock_id, cause_reason, notes)
            VALUES (?, ?, 'destete', ?, ?, ?, 'Destete de terneros', ?)
        """).params(UUID.randomUUID().toString(), weanedBatchId, req.calf_count(), originPaddockId, targetPaddockId, note).update();

        return Map.of(
                "status", "success",
                "weaned_batch_id", weanedBatchId,
                "weaned_batch_name", newBatchName,
                "calf_count", req.calf_count(),
                "mother_batch_id", motherBatchId
        );
    }

    @Transactional
    public Map<String, Object> reclassifyBatch(String batchId, BatchReclassifyRequest req) {
        if (req == null || req.target_category_id() == null || req.target_category_id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar la categoría de destino");
        }

        Optional<Map<String, Object>> batchOpt = jdbcClient.sql(
                "SELECT id, name, paddock_id, category_id, head_count, average_weight_kg FROM livestock_batches WHERE id = ?")
                .param(batchId).query().listOfRows().stream().findFirst();
        if (batchOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }

        Optional<String> targetCatNameOpt = jdbcClient.sql("SELECT name FROM livestock_categories WHERE id = ?")
                .param(req.target_category_id()).query(String.class).optional();
        if (targetCatNameOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Categoría de destino no encontrada");
        }

        Map<String, Object> batch = batchOpt.get();
        int currentCount = ((Number) batch.get("head_count")).intValue();
        int moveHeads = (req.head_count() != null && req.head_count() > 0) ? req.head_count() : currentCount;
        if (moveHeads <= 0 || moveHeads > Math.max(1, currentCount)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La cantidad de cabezas a recategorizar debe estar entre 1 y " + currentCount);
        }

        String targetBatchId = batchId;
        boolean fullReclassify = moveHeads >= currentCount;
        String physState = (req.physiological_state() != null && !req.physiological_state().isBlank())
                ? req.physiological_state().trim().toLowerCase()
                : "general";

        if (fullReclassify) {
            String updatedName = (req.new_batch_name() != null && !req.new_batch_name().isBlank())
                    ? req.new_batch_name().trim()
                    : (String) batch.get("name");
            try {
                jdbcClient.sql("""
                    UPDATE livestock_batches
                    SET category_id = ?, name = ?, physiological_state = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE id = ?
                """).params(req.target_category_id(), updatedName, physState, batchId).update();
            } catch (Exception ex) {
                jdbcClient.sql("UPDATE livestock_batches SET category_id = ?, name = ? WHERE id = ?")
                        .params(req.target_category_id(), updatedName, batchId).update();
            }
        } else {
            jdbcClient.sql("UPDATE livestock_batches SET head_count = head_count - ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?")
                    .params(moveHeads, batchId).update();

            targetBatchId = UUID.randomUUID().toString();
            String subName = (req.new_batch_name() != null && !req.new_batch_name().isBlank())
                    ? req.new_batch_name().trim()
                    : batch.get("name") + " (" + targetCatNameOpt.get() + ")";
            try {
                jdbcClient.sql("""
                    INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg, physiological_state)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                """).params(targetBatchId, batch.get("paddock_id"), req.target_category_id(), subName,
                        moveHeads, batch.get("average_weight_kg"), physState).update();
            } catch (Exception ex) {
                jdbcClient.sql("""
                    INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg)
                    VALUES (?, ?, ?, ?, ?, ?)
                """).params(targetBatchId, batch.get("paddock_id"), req.target_category_id(), subName,
                        moveHeads, batch.get("average_weight_kg")).update();
            }
        }

        // Actualizar caravanas individuales vinculadas
        try {
            if (req.animal_ids() != null && !req.animal_ids().isEmpty()) {
                for (String aid : req.animal_ids()) {
                    if (aid == null || aid.isBlank()) continue;
                    jdbcClient.sql("""
                        UPDATE individual_animals
                        SET category_id = ?, batch_id = ?, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ? OR tag_number = ?
                    """).params(req.target_category_id(), targetBatchId, aid, aid).update();

                    jdbcClient.sql("""
                        INSERT INTO animal_events (id, animal_id, event_type, description)
                        VALUES (?, (SELECT id FROM individual_animals WHERE id = ? OR tag_number = ? LIMIT 1), 'pase_categoria', ?)
                    """).params(UUID.randomUUID().toString(), aid, aid,
                            "Pase de categoría a " + targetCatNameOpt.get()).update();
                }
            } else if (fullReclassify) {
                jdbcClient.sql("UPDATE individual_animals SET category_id = ?, updated_at = CURRENT_TIMESTAMP WHERE batch_id = ? AND status = 'activo'")
                        .params(req.target_category_id(), batchId).update();
            }
        } catch (Exception ignored) {}

        String notes = (req.notes() != null && !req.notes().isBlank())
                ? req.notes().trim()
                : "Pase de categoría a " + targetCatNameOpt.get() + " (" + moveHeads + " cab)";
        jdbcClient.sql("""
            INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, destination_paddock_id, cause_reason, notes)
            VALUES (?, ?, 'cambio_categoria', ?, ?, ?, 'Pase de categoría', ?)
        """).params(UUID.randomUUID().toString(), targetBatchId, moveHeads, batch.get("paddock_id"), batch.get("paddock_id"), notes).update();

        return Map.of(
                "status", "success",
                "target_batch_id", targetBatchId,
                "target_category_name", targetCatNameOpt.get(),
                "heads_reclassified", moveHeads,
                "full_batch", fullReclassify
        );
    }

    public List<Map<String, Object>> getAllPaddocks() {
        List<Map<String, Object>> raw = jdbcClient.sql("""
            SELECT 
                p.*, 
                COALESCE(SUM(lb.head_count), 0) as total_heads,
                COALESCE(SUM(lb.head_count * CASE 
                    WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg 
                    WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg 
                    ELSE 380.0 
                END), 0.0) as total_weight_kg
            FROM paddocks p
            LEFT JOIN livestock_batches lb ON p.id = lb.paddock_id
            LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
            GROUP BY p.id
            ORDER BY p.name ASC
        """).query().listOfRows();

        List<Map<String, Object>> batchRows;
        try {
            batchRows = jdbcClient.sql("""
                SELECT lb.paddock_id, lb.head_count,
                       COALESCE(lb.physiological_state, 'general') as physiological_state,
                       CASE WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg
                            WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg
                            ELSE 380.0 END as eff_weight,
                       lc.name as category_name
                FROM livestock_batches lb
                LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
                WHERE lb.head_count > 0
            """).query().listOfRows();
        } catch (Exception ex) {
            batchRows = jdbcClient.sql("""
                SELECT lb.paddock_id, lb.head_count,
                       'general' as physiological_state,
                       CASE WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg
                            WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg
                            ELSE 380.0 END as eff_weight,
                       lc.name as category_name
                FROM livestock_batches lb
                LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
                WHERE lb.head_count > 0
            """).query().listOfRows();
        }

        Map<String, Double> evByPaddock = new HashMap<>();
        for (Map<String, Object> b : batchRows) {
            String pid = java.util.Objects.toString(b.get("paddock_id"), null);
            if (pid == null) continue;
            long bHeads = ((Number) b.get("head_count")).longValue();
            double bWeight = ((Number) b.get("eff_weight")).doubleValue();
            double evHead = IntelligenceService.calculatePhysiologicalEvPerHead(
                    (String) b.get("category_name"),
                    (String) b.get("physiological_state"),
                    bWeight
            );
            evByPaddock.merge(pid, bHeads * evHead, Double::sum);
        }

        java.time.LocalDate today = java.time.LocalDate.now();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : raw) {
            Map<String, Object> p = new HashMap<>(r);
            String paddockId = java.util.Objects.toString(r.get("id"), null);
            long heads = ((Number) r.get("total_heads")).longValue();
            double ha = ((Number) r.get("hectares")).doubleValue();
            double totalWeight = ((Number) r.get("total_weight_kg")).doubleValue();
            double totalEv = Math.round(evByPaddock.getOrDefault(paddockId, totalWeight / 400.0) * 100.0) / 100.0;
            double stockingEvHa = ha > 0 ? Math.round((totalEv / ha) * 100.0) / 100.0 : 0.0;
            double stockingHeadsHa = ha > 0 ? Math.round((heads / ha) * 100.0) / 100.0 : 0.0;

            p.putIfAbsent("forage_type", "campo_natural");
            p.putIfAbsent("estimated_biomass_kg_dm_ha", 1800.0);
            p.putIfAbsent("min_residual_kg_dm_ha", 800.0);
            p.put("total_weight_kg", totalWeight);
            p.put("total_ev", totalEv);
            p.put("stocking_ev_ha", stockingEvHa);
            p.put("stocking_heads_ha", stockingHeadsHa);

            // Carga y Semáforo Técnico Ganadero
            if (heads == 0) {
                p.put("stocking_level", "descanso");
                p.put("stocking_badge", "🌱 0.00 EV/ha (Descanso)");
                p.put("stocking_desc", "Potrero sin hacienda en descanso forrajero.");
            } else if (stockingEvHa < 0.40) {
                p.put("stocking_level", "baja_carga");
                p.put("stocking_badge", "🟡 " + String.format(Locale.US, "%.2f", stockingEvHa) + " EV/ha (Baja Carga)");
                p.put("stocking_desc", "Carga holgada / Subutilizado. Admite más cabezas.");
            } else if (stockingEvHa <= 1.25) {
                p.put("stocking_level", "optimo");
                p.put("stocking_badge", "🟢 " + String.format(Locale.US, "%.2f", stockingEvHa) + " EV/ha (Carga Óptima)");
                p.put("stocking_desc", "Presión de pastoreo equilibrada y sustentable.");
            } else {
                p.put("stocking_level", "sobrepastoreo");
                p.put("stocking_badge", "🔴 " + String.format(Locale.US, "%.2f", stockingEvHa) + " EV/ha (¡Alta Carga!)");
                p.put("stocking_desc", "¡Alerta sobrepastoreo crítico! Rotar hacienda para cuidar pastura.");
            }

            if (heads > 0) {
                Optional<String> lastEntry = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE destination_paddock_id = ?
                """).param(paddockId).query(String.class).optional();
                java.time.LocalDate entryDate = lastEntry.filter(s -> !s.isBlank()).map(java.time.LocalDate::parse).orElse(today.minusDays(5));
                long days = Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(entryDate, today));
                p.put("rotation_days", days);
                p.put("rotation_level", days <= 7 ? "optimo" : (days <= 14 ? "atencion" : "sobrepastoreo"));
                p.put("rotation_badge", (days <= 7 ? "🟢 " : (days <= 14 ? "🟡 " : "🔴 ")) + days + " días pastoreo");
            } else {
                Optional<String> lastExit = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE origin_paddock_id = ?
                """).param(paddockId).query(String.class).optional();
                java.time.LocalDate exitDate = lastExit.filter(s -> !s.isBlank()).map(java.time.LocalDate::parse).orElse(today.minusDays(30));
                long days = Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(exitDate, today));
                p.put("rotation_days", days);
                p.put("rotation_level", days < 25 ? "descanso" : "recuperado");
                p.put("rotation_badge", (days < 25 ? "🌱 " : "🌿 ") + days + " días descanso");
            }
            list.add(p);
        }
        return list;
    }

    public Map<String, Object> createPaddock(PaddockCreate p) {
        String newId = UUID.randomUUID().toString();
        String forageType = (p.forage_type() != null && !p.forage_type().isBlank()) ? p.forage_type().trim().toLowerCase() : "campo_natural";
        double biomass = p.estimated_biomass_kg_dm_ha() != null ? p.estimated_biomass_kg_dm_ha() : 1800.0;
        double minResidual = p.min_residual_kg_dm_ha() != null ? p.min_residual_kg_dm_ha() : 800.0;

        try {
            jdbcClient.sql("""
                INSERT INTO paddocks (
                    id, name, hectares, forage_type,
                    estimated_biomass_kg_dm_ha, min_residual_kg_dm_ha, max_grazing_days, min_rest_days,
                    last_forage_assessment_date
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_DATE)
            """).params(newId, p.name(), p.hectares(), forageType, biomass, minResidual, p.max_grazing_days(), p.min_rest_days())
                .update();
        } catch (Exception ex) {
            jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES (?, ?, ?)")
                    .params(newId, p.name(), p.hectares())
                    .update();
        }

        return Map.of("id", newId, "status", "success");
    }

    public Map<String, Object> updatePaddock(String id, PaddockCreate p) {
        Optional<Map<String, Object>> existing = jdbcClient.sql("SELECT id FROM paddocks WHERE id = ?")
                .param(id).query().listOfRows().stream().findFirst();
        if (existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Potrero no encontrado");
        }
        String forageType = (p.forage_type() != null && !p.forage_type().isBlank()) ? p.forage_type().trim().toLowerCase() : "campo_natural";
        double biomass = p.estimated_biomass_kg_dm_ha() != null ? p.estimated_biomass_kg_dm_ha() : 1800.0;
        double minResidual = p.min_residual_kg_dm_ha() != null ? p.min_residual_kg_dm_ha() : 800.0;

        try {
            jdbcClient.sql("""
                UPDATE paddocks
                SET name = COALESCE(?, name),
                    hectares = COALESCE(?, hectares),
                    forage_type = ?,
                    estimated_biomass_kg_dm_ha = ?,
                    min_residual_kg_dm_ha = ?,
                    max_grazing_days = ?,
                    min_rest_days = ?,
                    last_forage_assessment_date = CURRENT_DATE
                WHERE id = ?
            """).params(p.name(), p.hectares(), forageType, biomass, minResidual, p.max_grazing_days(), p.min_rest_days(), id)
                .update();
        } catch (Exception ex) {
            jdbcClient.sql("UPDATE paddocks SET name = COALESCE(?, name), hectares = COALESCE(?, hectares) WHERE id = ?")
                    .params(p.name(), p.hectares(), id)
                    .update();
        }
        return Map.of("id", id, "status", "success", "message", "Potrero y oferta forrajera actualizados");
    }

    public Map<String, Object> updatePaddockGeometry(String id, PaddockGeometryUpdate dto) {
        Optional<Map<String, Object>> existing = jdbcClient.sql("SELECT id FROM paddocks WHERE id = ?")
                .param(id).query().listOfRows().stream().findFirst();
        if (existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Potrero no encontrado");
        }
        String geojson = (dto != null && dto.geometry_geojson() != null && !dto.geometry_geojson().isBlank())
                ? dto.geometry_geojson().trim()
                : null;
        jdbcClient.sql("UPDATE paddocks SET geometry_geojson = ? WHERE id = ?")
                .params(geojson, id).update();
        return Map.of("id", id, "status", "success", "has_geometry", geojson != null);
    }

    public List<Map<String, Object>> getAllCategories() {
        return jdbcClient.sql("SELECT * FROM livestock_categories ORDER BY name ASC").query().listOfRows();
    }

    public Map<String, Object> createCategory(CategoryRequest dto) {
        if (dto == null || dto.name() == null || dto.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del tipo de animal es obligatorio");
        }
        String cleanName = dto.name().trim();
        String cleanDesc = (dto.description() != null && !dto.description().isBlank()) ? dto.description().trim() : null;

        long existing = jdbcClient.sql("SELECT COUNT(*) FROM livestock_categories WHERE LOWER(name) = LOWER(?)")
                .param(cleanName).query(Long.class).single();
        if (existing > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un tipo de animal llamado '" + cleanName + "'");
        }

        String id = UUID.randomUUID().toString();
        try {
            jdbcClient.sql("INSERT INTO livestock_categories (id, name, description) VALUES (?, ?, ?)")
                    .params(id, cleanName, cleanDesc).update();
        } catch (Exception ex) {
            // Compatibilidad con esquema SQLite local (sin columna description y con target_gender NOT NULL)
            jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, ?, 'mixto', 350.0)")
                    .params(id, cleanName).update();
        }
        return Map.of("id", id, "name", cleanName, "status", "success");
    }

    public Map<String, Object> updateCategory(String id, CategoryRequest dto) {
        if (dto == null || dto.name() == null || dto.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del tipo de animal es obligatorio");
        }
        String cleanName = dto.name().trim();
        String cleanDesc = (dto.description() != null && !dto.description().isBlank()) ? dto.description().trim() : null;

        long duplicate = jdbcClient.sql("SELECT COUNT(*) FROM livestock_categories WHERE LOWER(name) = LOWER(?) AND id <> ?")
                .params(cleanName, id).query(Long.class).single();
        if (duplicate > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe otro tipo de animal llamado '" + cleanName + "'");
        }

        int updated;
        try {
            updated = jdbcClient.sql("UPDATE livestock_categories SET name = ?, description = COALESCE(?, description) WHERE id = ?")
                    .params(cleanName, cleanDesc, id).update();
        } catch (Exception ex) {
            updated = jdbcClient.sql("UPDATE livestock_categories SET name = ? WHERE id = ?")
                    .params(cleanName, id).update();
        }
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tipo de animal no encontrado");
        }
        return Map.of("id", id, "name", cleanName, "status", "success");
    }

    public Map<String, Object> deleteCategory(String id) {
        long usedInBatches = jdbcClient.sql("SELECT COUNT(*) FROM livestock_batches WHERE category_id = ?")
                .param(id).query(Long.class).single();
        long usedInAnimals = jdbcClient.sql("SELECT COUNT(*) FROM individual_animals WHERE category_id = ?")
                .param(id).query(Long.class).single();
        if (usedInBatches > 0 || usedInAnimals > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede eliminar este tipo de animal porque está en uso por lotes o caravanas");
        }

        int deleted = jdbcClient.sql("DELETE FROM livestock_categories WHERE id = ?")
                .param(id).update();
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tipo de animal no encontrado");
        }
        return Map.of("id", id, "status", "deleted");
    }

    public List<Map<String, Object>> getAllWarehouses() {
        return jdbcClient.sql("SELECT * FROM warehouses ORDER BY name ASC").query().listOfRows();
    }

    public List<Map<String, Object>> getHistoryMovements(int limit) {
        return jdbcClient.sql("""
            SELECT 
                lm.id, lm.movement_type, lm.quantity, lm.movement_date, lm.cause_reason, lm.notes,
                lb.name as batch_name,
                po.name as origin_paddock,
                pd.name as destination_paddock
            FROM livestock_movements lm
            JOIN livestock_batches lb ON lm.batch_id = lb.id
            LEFT JOIN paddocks po ON lm.origin_paddock_id = po.id
            LEFT JOIN paddocks pd ON lm.destination_paddock_id = pd.id
            ORDER BY lm.created_at DESC
            LIMIT ?
        """).param(limit).query().listOfRows();
    }
}
