package com.agrostock.service;

import com.agrostock.dto.AnimalCreate;
import com.agrostock.dto.AnimalStatusUpdate;
import com.agrostock.dto.AnimalTreatmentCreate;
import com.agrostock.dto.AnimalWeighing;
import com.agrostock.dto.BulkAnimalDeleteRequest;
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
                a.reproductive_status, a.insemination_date, a.expected_calving_date, a.slaughter_target_date,
                a.target_weight_kg,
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

        // Cargar todos los pesajes para calcular GDP (Ganancia Diaria de Peso)
        List<Map<String, Object>> allWeighings = jdbcClient.sql("""
            SELECT animal_id, event_date, weight_kg, created_at
            FROM animal_events
            WHERE event_type = 'pesaje' AND weight_kg > 0
            ORDER BY event_date ASC, created_at ASC
        """).query().listOfRows();

        Map<String, List<Map<String, Object>>> weighingsByAnimal = new HashMap<>();
        for (Map<String, Object> w : allWeighings) {
            String aid = (String) w.get("animal_id");
            weighingsByAnimal.computeIfAbsent(aid, k -> new ArrayList<>()).add(w);
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> animal = new HashMap<>(r);
            String animalId = (String) r.get("id");
            String batchId = (String) r.get("batch_id");

            // Carencia farmacológica (lote + tratamiento individual)
            enrichWithdrawal(animal, animalId, batchId, today);

            // 1. Cálculo de Ganancia Diaria de Peso (GDP) primero
            List<Map<String, Object>> animalWeighings = weighingsByAnimal.getOrDefault(animalId, Collections.emptyList());
            enrichGdp(animal, animalWeighings);

            // 2. Cálculos Reproductivos y Proyección de Crecimiento / Faena
            enrichReproductiveAndSlaughter(animal, today);

            result.add(animal);
        }

        return result;
    }

    public Map<String, Object> getAnimalById(String idOrTag) {
        Optional<Map<String, Object>> animalOpt = jdbcClient.sql("""
            SELECT 
                a.id, a.tag_number, a.name, a.breed, a.gender, a.birth_date, a.weight_kg,
                a.status, a.rfid_chip, a.notes, a.created_at,
                a.reproductive_status, a.insemination_date, a.expected_calving_date, a.slaughter_target_date,
                a.target_weight_kg,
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
            ORDER BY ae.event_date ASC, ae.created_at ASC
        """).param(animalId).query().listOfRows();

        // Enriquecer eventos de pesaje con Ganancia Diaria de Peso (GDP) incremental
        List<Map<String, Object>> weighingsList = new ArrayList<>();
        List<Map<String, Object>> enrichedEvents = new ArrayList<>();
        Map<String, Object> prevWeighing = null;

        for (Map<String, Object> ev : events) {
            Map<String, Object> eventMap = new HashMap<>(ev);
            if ("pesaje".equalsIgnoreCase((String) eventMap.get("event_type")) && eventMap.get("weight_kg") != null) {
                weighingsList.add(eventMap);
                if (prevWeighing != null) {
                    try {
                        double w1 = ((Number) prevWeighing.get("weight_kg")).doubleValue();
                        double w2 = ((Number) eventMap.get("weight_kg")).doubleValue();
                        LocalDate d1 = LocalDate.parse((String) prevWeighing.get("event_date"));
                        LocalDate d2 = LocalDate.parse((String) eventMap.get("event_date"));
                        long days = ChronoUnit.DAYS.between(d1, d2);
                        double gain = Math.round((w2 - w1) * 100.0) / 100.0;
                        eventMap.put("interval_gain_kg", gain);
                        eventMap.put("interval_days", days);
                        if (days > 0) {
                            double gdp = Math.round((gain / days) * 100.0) / 100.0;
                            eventMap.put("interval_gdp", gdp);
                            String sign = gdp > 0 ? "+" : "";
                            eventMap.put("interval_gdp_text", sign + String.format(Locale.US, "%.2f", gdp) + " kg/d");
                        } else {
                            eventMap.put("interval_gdp", 0.0);
                            eventMap.put("interval_gdp_text", "0.00 kg/d");
                        }
                    } catch (Exception ignored) {}
                }
                prevWeighing = eventMap;
            }
            enrichedEvents.add(eventMap);
        }

        // Invertir para mostrar de más reciente a más antiguo
        Collections.reverse(enrichedEvents);
        animal.put("events", enrichedEvents);

        // Enriquecer animal con su GDP general primero
        enrichGdp(animal, weighingsList);

        // Ahora enriquecer con Reproductivo y Proyección de Faena (con GDP disponible)
        enrichReproductiveAndSlaughter(animal, today);

        // 2. Historial de Vacunación del Lote y Carencia combinada (Lote + Individual)
        if (batchId != null) {
            List<Map<String, Object>> batchVaccines = jdbcClient.sql("""
                SELECT he.*, s.name as supply_name, s.unit_of_measure, s.withdrawal_days
                FROM health_events he
                JOIN supplies s ON he.supply_id = s.id
                WHERE he.batch_id = ?
                ORDER BY he.application_date DESC
            """).param(batchId).query().listOfRows();
            animal.put("batch_vaccines", batchVaccines);
        } else {
            animal.put("batch_vaccines", Collections.emptyList());
        }
        enrichWithdrawal(animal, animalId, batchId, today);

        return animal;
    }

    private void enrichWithdrawal(Map<String, Object> animal, String animalId, String batchId, LocalDate today) {
        LocalDate latestEnd = null;
        String medicine = null;
        String source = null;

        if (batchId != null && !batchId.isBlank()) {
            Optional<Map<String, Object>> batchW = jdbcClient.sql("""
                SELECT he.withdrawal_end_date, s.name as medicine_name
                FROM health_events he
                JOIN supplies s ON he.supply_id = s.id
                WHERE he.batch_id = ? AND he.withdrawal_end_date >= ?
                ORDER BY he.withdrawal_end_date DESC
                LIMIT 1
            """).params(batchId, today.toString()).query().listOfRows().stream().findFirst();

            if (batchW.isPresent() && batchW.get().get("withdrawal_end_date") != null) {
                try {
                    latestEnd = LocalDate.parse((String) batchW.get().get("withdrawal_end_date"));
                    medicine = (String) batchW.get().get("medicine_name");
                    source = "lote";
                } catch (Exception ignored) {}
            }
        }

        try {
            Optional<Map<String, Object>> indW = jdbcClient.sql("""
                SELECT ae.withdrawal_end_date, COALESCE(s.name, 'Tratamiento individual') as medicine_name
                FROM animal_events ae
                LEFT JOIN supplies s ON ae.supply_id = s.id
                WHERE ae.animal_id = ? AND ae.withdrawal_end_date IS NOT NULL AND ae.withdrawal_end_date >= ?
                ORDER BY ae.withdrawal_end_date DESC
                LIMIT 1
            """).params(animalId, today.toString()).query().listOfRows().stream().findFirst();

            if (indW.isPresent() && indW.get().get("withdrawal_end_date") != null) {
                LocalDate indEnd = LocalDate.parse((String) indW.get().get("withdrawal_end_date"));
                if (latestEnd == null || indEnd.isAfter(latestEnd) || indEnd.isEqual(latestEnd)) {
                    latestEnd = indEnd;
                    medicine = (String) indW.get().get("medicine_name");
                    source = "individual";
                }
            }
        } catch (Exception ignored) {
            // Compatibilidad con esquemas de prueba antiguos sin columna withdrawal_end_date en animal_events
        }

        if (latestEnd != null) {
            long daysLeft = Math.max(0, ChronoUnit.DAYS.between(today, latestEnd) + 1);
            animal.put("is_under_withdrawal", true);
            animal.put("withdrawal_days_left", daysLeft);
            animal.put("withdrawal_medicine", medicine);
            animal.put("withdrawal_end_date", latestEnd.toString());
            animal.put("withdrawal_source", source);
        } else {
            animal.put("is_under_withdrawal", false);
            animal.put("withdrawal_days_left", 0);
            animal.put("withdrawal_source", null);
        }
    }

    private void enrichReproductiveAndSlaughter(Map<String, Object> animal, LocalDate today) {
        String repro = (String) animal.get("reproductive_status");
        if (repro == null || repro.isBlank()) repro = "normal";
        animal.put("reproductive_status", repro);

        String inseminationDateStr = (String) animal.get("insemination_date");
        String calvingDateStr = (String) animal.get("expected_calving_date");

        // ===== 1. CALCULADORA GESTACIONAL AUTOMÁTICA =====
        if ("prenada".equalsIgnoreCase(repro) || "en_celo".equalsIgnoreCase(repro)) {
            LocalDate insDate = null;
            if (inseminationDateStr != null && !inseminationDateStr.isBlank()) {
                try {
                    insDate = LocalDate.parse(inseminationDateStr);
                } catch (Exception ignored) {}
            }

            LocalDate calvingDate = null;
            if (calvingDateStr != null && !calvingDateStr.isBlank()) {
                try {
                    calvingDate = LocalDate.parse(calvingDateStr);
                } catch (Exception ignored) {}
            }

            // Si hay fecha de inseminación pero no de parto, calcular automáticamente a 283 días
            if (insDate != null && calvingDate == null) {
                calvingDate = insDate.plusDays(283);
                calvingDateStr = calvingDate.toString();
                animal.put("expected_calving_date", calvingDateStr);
            } else if (insDate == null && calvingDate != null) {
                // Si hay fecha de parto estimada pero no de inseminación, deducir fecha estimada de servicio
                insDate = calvingDate.minusDays(283);
                animal.put("insemination_date", insDate.toString());
            }

            if (insDate != null) {
                long gestationDays = Math.max(0, ChronoUnit.DAYS.between(insDate, today));
                animal.put("gestation_days", gestationDays);
                int progressPct = (int) Math.min(100, Math.max(0, Math.round((gestationDays / 283.0) * 100)));
                animal.put("gestation_progress_pct", progressPct);

                // Hitos automáticos de gestación bovina
                LocalDate tactoDate = insDate.plusDays(45);
                animal.put("tacto_date", tactoDate.toString());
                if (today.isBefore(tactoDate)) {
                    long d = ChronoUnit.DAYS.between(today, tactoDate);
                    animal.put("tacto_status", "Faltan " + d + " días para ecografía / tacto rectal");
                    animal.put("tacto_badge", "Programar (" + d + "d)");
                } else if (gestationDays <= 70) {
                    animal.put("tacto_status", "¡Período óptimo para confirmación de preñez por tacto!");
                    animal.put("tacto_badge", "¡Momento Óptimo!");
                } else {
                    animal.put("tacto_status", "Tacto realizado / superado");
                    animal.put("tacto_badge", "Confirmado");
                }

                // Secado de ubre (60 días antes del parto = día 223)
                LocalDate dryingDate = insDate.plusDays(223);
                animal.put("drying_date", dryingDate.toString());
                if (today.isBefore(dryingDate)) {
                    long d = ChronoUnit.DAYS.between(today, dryingDate);
                    animal.put("drying_status", "Faltan " + d + " días para secar ubre");
                    animal.put("drying_badge", "En lactancia / ordeñe");
                } else if (gestationDays <= 283) {
                    animal.put("drying_status", "🥛 Secado de ubre recomendado (descanso pre-parto)");
                    animal.put("drying_badge", "🥛 Secado Prioritario");
                } else {
                    animal.put("drying_status", "Etapa de secado cumplida");
                    animal.put("drying_badge", "Cumplido");
                }

                // Tercio de gestación
                if (gestationDays <= 94) {
                    animal.put("gestation_trimester", "1er Tercio (0-94d • Fijación embrionaria)");
                } else if (gestationDays <= 188) {
                    animal.put("gestation_trimester", "2do Tercio (95-188d • Crecimiento estable)");
                } else {
                    animal.put("gestation_trimester", "3er Tercio (189-283d • Máximo desarrollo fetal)");
                }
            } else {
                animal.put("gestation_days", null);
                animal.put("gestation_progress_pct", 0);
            }

            if (calvingDate != null) {
                long diff = ChronoUnit.DAYS.between(today, calvingDate);
                animal.put("days_to_calving", diff);
                if (diff <= 25 && diff >= 0) {
                    animal.put("is_maternity_alert", true);
                    animal.put("calving_status_text", "🚨 Pre-parto inminente (" + diff + " días) - Trasladar a Maternidad");
                } else if (diff > 25) {
                    animal.put("is_maternity_alert", false);
                    animal.put("calving_status_text", "Faltan " + diff + " días para parir (" + calvingDateStr + ")");
                } else if (diff == 0) {
                    animal.put("is_maternity_alert", true);
                    animal.put("calving_status_text", "¡Fecha estimada de parto HOY!");
                } else {
                    animal.put("is_maternity_alert", false);
                    animal.put("calving_status_text", "Parición cumplida hace " + (-diff) + " días");
                }
            } else {
                animal.put("days_to_calving", null);
                animal.put("calving_status_text", null);
                animal.put("is_maternity_alert", false);
            }
        } else {
            animal.put("gestation_days", null);
            animal.put("gestation_progress_pct", 0);
            animal.put("days_to_calving", null);
            animal.put("calving_status_text", null);
            animal.put("is_maternity_alert", false);
        }

        // ===== 2. PROYECTOR DE CRECIMIENTO Y FECHA ESTIMADA DE FAENA =====
        double currentWeight = animal.get("weight_kg") != null ? ((Number) animal.get("weight_kg")).doubleValue() : 0.0;
        double targetWeight = 420.0;
        if (animal.get("target_weight_kg") != null) {
            double tw = ((Number) animal.get("target_weight_kg")).doubleValue();
            if (tw > 50.0) targetWeight = tw;
        }
        animal.put("target_weight_kg", targetWeight);

        double kgRemaining = Math.max(0.0, Math.round((targetWeight - currentWeight) * 10.0) / 10.0);
        animal.put("weight_to_target_kg", kgRemaining);

        int slaughterProgressPct = currentWeight > 0 ? (int) Math.min(100, Math.max(0, Math.round((currentWeight / targetWeight) * 100))) : 0;
        animal.put("slaughter_progress_pct", slaughterProgressPct);

        Double gdp = animal.get("gdp_kg_day") != null ? ((Number) animal.get("gdp_kg_day")).doubleValue() : null;

        if (currentWeight >= targetWeight && currentWeight > 0) {
            animal.put("is_slaughter_ready", true);
            animal.put("projected_days_to_slaughter", 0);
            animal.put("projected_slaughter_date", today.toString());
            animal.put("slaughter_projection_text", "🎉 ¡Peso de faena alcanzado! (" + (int)currentWeight + " kg / " + (int)targetWeight + " kg objetivo)");
        } else {
            animal.put("is_slaughter_ready", false);
            double effectiveGdp = (gdp != null && gdp > 0.05) ? gdp : 0.65;
            long projectedDays = (long) Math.ceil(kgRemaining / effectiveGdp);
            LocalDate projDate = today.plusDays(projectedDays);
            animal.put("projected_days_to_slaughter", projectedDays);
            animal.put("projected_slaughter_date", projDate.toString());

            if (gdp != null && gdp > 0.05) {
                animal.put("slaughter_projection_text", "Faltan " + kgRemaining + " kg • ~" + projectedDays + " días (" + projDate.toString() + ") a " + String.format(Locale.US, "%.2f", gdp) + " kg/d");
            } else {
                animal.put("slaughter_projection_text", "Faltan " + kgRemaining + " kg • ~" + projectedDays + " días (estimado a 0.65 kg/d: " + projDate.toString() + ")");
            }
        }
    }

    private void enrichGdp(Map<String, Object> animal, List<Map<String, Object>> weighings) {
        if (weighings == null || weighings.isEmpty()) {
            animal.put("gdp_kg_day", null);
            animal.put("gdp_diff_kg", null);
            animal.put("gdp_days", null);
            animal.put("gdp_text", "Sin pesajes");
            animal.put("gdp_level", "sin_datos");
            return;
        }
        if (weighings.size() == 1) {
            animal.put("gdp_kg_day", null);
            animal.put("gdp_diff_kg", null);
            animal.put("gdp_days", null);
            animal.put("gdp_text", "1er pesaje registrado");
            animal.put("gdp_level", "inicial");
            return;
        }

        Map<String, Object> last = weighings.get(weighings.size() - 1);
        Map<String, Object> prev = weighings.get(weighings.size() - 2);

        double wLast = ((Number) last.get("weight_kg")).doubleValue();
        double wPrev = ((Number) prev.get("weight_kg")).doubleValue();
        String dLastStr = (String) last.get("event_date");
        String dPrevStr = (String) prev.get("event_date");

        try {
            LocalDate dLast = LocalDate.parse(dLastStr);
            LocalDate dPrev = LocalDate.parse(dPrevStr);
            long days = ChronoUnit.DAYS.between(dPrev, dLast);
            double diff = wLast - wPrev;
            animal.put("gdp_diff_kg", Math.round(diff * 100.0) / 100.0);
            animal.put("gdp_days", days);

            if (days > 0) {
                double gdp = Math.round((diff / days) * 100.0) / 100.0;
                animal.put("gdp_kg_day", gdp);
                String sign = gdp > 0 ? "+" : "";
                animal.put("gdp_text", sign + String.format(Locale.US, "%.2f", gdp) + " kg/d");

                if (gdp >= 0.80) {
                    animal.put("gdp_level", "excelente");
                } else if (gdp >= 0.40) {
                    animal.put("gdp_level", "bueno");
                } else if (gdp >= 0.0) {
                    animal.put("gdp_level", "mantenimiento");
                } else {
                    animal.put("gdp_level", "alerta");
                }
            } else {
                animal.put("gdp_kg_day", 0.0);
                animal.put("gdp_text", "0.00 kg/d");
                animal.put("gdp_level", "mantenimiento");
            }
        } catch (Exception e) {
            animal.put("gdp_kg_day", null);
            animal.put("gdp_diff_kg", null);
            animal.put("gdp_days", null);
            animal.put("gdp_text", "Sin datos");
            animal.put("gdp_level", "sin_datos");
        }
    }

    public Map<String, Object> createAnimal(AnimalCreate dto) {
        if (dto.tag_number() == null || dto.tag_number().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El número de caravana es obligatorio");
        }

        Optional<String> existing = jdbcClient.sql("SELECT id FROM individual_animals WHERE UPPER(tag_number) = UPPER(?)")
                .param(dto.tag_number().trim())
                .query(String.class)
                .optional();

        if (existing.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un animal registrado con la caravana " + dto.tag_number());
        }

        String newId = UUID.randomUUID().toString();
        double weight = dto.weight_kg() != null ? dto.weight_kg() : 0.0;
        String reproStatus = dto.reproductive_status() != null && !dto.reproductive_status().isBlank() ? dto.reproductive_status() : "normal";

        Double targetWeight = dto.target_weight_kg() != null && dto.target_weight_kg() > 0 ? dto.target_weight_kg() : 420.0;

        jdbcClient.sql("""
            INSERT INTO individual_animals (
                id, tag_number, batch_id, category_id, paddock_id, name,
                breed, gender, birth_date, weight_kg, status, rfid_chip, notes,
                reproductive_status, insemination_date, expected_calving_date, slaughter_target_date, target_weight_kg
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'activo', ?, ?, ?, ?, ?, ?, ?)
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
                dto.notes(),
                reproStatus,
                dto.insemination_date(),
                dto.expected_calving_date(),
                dto.slaughter_target_date(),
                targetWeight
        ).update();

        if (weight > 0) {
            jdbcClient.sql("""
                INSERT INTO animal_events (id, animal_id, event_type, weight_kg, description)
                VALUES (?, ?, 'pesaje', ?, 'Pesaje inicial al dar de alta la caravana')
            """).params(UUID.randomUUID().toString(), newId, weight).update();
        }

        return Map.of("id", newId, "status", "success", "tag_number", dto.tag_number().trim().toUpperCase());
    }

    public Map<String, Object> updateStatus(String animalId, AnimalStatusUpdate dto) {
        String repro = dto.reproductive_status() != null && !dto.reproductive_status().isBlank() ? dto.reproductive_status() : "normal";
        Double targetWeight = dto.target_weight_kg() != null && dto.target_weight_kg() > 0 ? dto.target_weight_kg() : 420.0;
        
        int updated = jdbcClient.sql("""
            UPDATE individual_animals 
            SET reproductive_status = ?,
                insemination_date = ?,
                expected_calving_date = ?,
                slaughter_target_date = ?,
                target_weight_kg = COALESCE(?, target_weight_kg, 420.0),
                updated_at = datetime('now', 'localtime')
            WHERE id = ?
        """).params(repro, dto.insemination_date(), dto.expected_calving_date(), dto.slaughter_target_date(), targetWeight, animalId).update();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado");
        }

        // Registrar evento de seguimiento
        String desc = "Actualización de estado: " + repro.toUpperCase();
        if ("prenada".equalsIgnoreCase(repro) && dto.expected_calving_date() != null) {
            desc += " (Fecha de parto prevista: " + dto.expected_calving_date() + ")";
        }
        if (dto.slaughter_target_date() != null && !dto.slaughter_target_date().isBlank()) {
            desc += " • Fecha prevista de faena: " + dto.slaughter_target_date();
        }

        jdbcClient.sql("""
            INSERT INTO animal_events (id, animal_id, event_type, description)
            VALUES (?, ?, 'reproduccion', ?)
        """).params(UUID.randomUUID().toString(), animalId, desc).update();

        return Map.of("status", "success", "message", "Estado reproductivo y faena actualizados");
    }

    public Map<String, Object> recordWeighing(String animalId, AnimalWeighing dto) {
        if (dto.weight_kg() == null || dto.weight_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El peso debe ser mayor a 0 kg");
        }

        // Obtener último pesaje previo para calcular Ganancia Diaria de Peso (GDP)
        Optional<Map<String, Object>> prevWeighingOpt = jdbcClient.sql("""
            SELECT weight_kg, event_date
            FROM animal_events
            WHERE animal_id = ? AND event_type = 'pesaje' AND weight_kg > 0
            ORDER BY event_date DESC, created_at DESC
            LIMIT 1
        """).param(animalId).query().listOfRows().stream().findFirst();

        int updated = jdbcClient.sql("UPDATE individual_animals SET weight_kg = ?, updated_at = datetime('now', 'localtime') WHERE id = ?")
                .params(dto.weight_kg(), animalId)
                .update();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado");
        }

        String operator = dto.operator_name() != null ? dto.operator_name() : "Operario de Manga";
        String notes = dto.notes() != null && !dto.notes().isBlank() ? dto.notes() : "Pesaje registrado en control de manga";

        jdbcClient.sql("""
            INSERT INTO animal_events (id, animal_id, event_type, weight_kg, operator_name, description)
            VALUES (?, ?, 'pesaje', ?, ?, ?)
        """).params(UUID.randomUUID().toString(), animalId, dto.weight_kg(), operator, notes).update();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "success");
        resp.put("new_weight", dto.weight_kg());

        if (prevWeighingOpt.isPresent()) {
            double prevWeight = ((Number) prevWeighingOpt.get().get("weight_kg")).doubleValue();
            String prevDateStr = (String) prevWeighingOpt.get().get("event_date");
            try {
                LocalDate prevDate = LocalDate.parse(prevDateStr);
                LocalDate today = LocalDate.now();
                long days = ChronoUnit.DAYS.between(prevDate, today);
                double diff = dto.weight_kg() - prevWeight;
                resp.put("previous_weight", prevWeight);
                resp.put("weight_gain_kg", Math.round(diff * 100.0) / 100.0);
                resp.put("days_between", days);
                if (days > 0) {
                    double gdp = Math.round((diff / days) * 100.0) / 100.0;
                    resp.put("new_gdp_kg_day", gdp);
                    String sign = gdp > 0 ? "+" : "";
                    resp.put("new_gdp_text", sign + String.format(Locale.US, "%.2f", gdp) + " kg/d");
                    resp.put("new_gdp_level", gdp >= 0.8 ? "excelente" : (gdp >= 0.4 ? "bueno" : (gdp >= 0 ? "mantenimiento" : "alerta")));
                } else {
                    resp.put("new_gdp_kg_day", 0.0);
                    resp.put("new_gdp_text", "0.00 kg/d");
                    resp.put("new_gdp_level", "mantenimiento");
                }
            } catch (Exception ignored) {}
        }

        return resp;
    }

    public Map<String, Object> recordTreatment(String animalId, AnimalTreatmentCreate dto) {
        if (dto == null || dto.supply_id() == null || dto.supply_id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe seleccionar un medicamento/insumo");
        }
        double dose = dto.dose() != null ? dto.dose() : 1.0;
        if (dose <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La dosis aplicada debe ser mayor a 0");
        }

        Optional<Map<String, Object>> animalOpt = jdbcClient.sql("SELECT id, tag_number FROM individual_animals WHERE id = ? OR tag_number = ? LIMIT 1")
                .params(animalId, animalId)
                .query().listOfRows().stream().findFirst();
        if (animalOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado");
        }
        String resolvedAnimalId = (String) animalOpt.get().get("id");
        String tagNumber = (String) animalOpt.get().get("tag_number");

        Optional<Map<String, Object>> supplyOpt = jdbcClient.sql("SELECT id, name, withdrawal_days, unit_of_measure FROM supplies WHERE id = ?")
                .param(dto.supply_id())
                .query().listOfRows().stream().findFirst();
        if (supplyOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicamento/insumo no encontrado");
        }

        String supplyName = (String) supplyOpt.get().get("name");
        int withdrawalDays = supplyOpt.get().get("withdrawal_days") != null
                ? ((Number) supplyOpt.get().get("withdrawal_days")).intValue()
                : 0;

        LocalDate eventDate = LocalDate.now();
        if (dto.event_date() != null && !dto.event_date().isBlank()) {
            try {
                eventDate = LocalDate.parse(dto.event_date().trim());
            } catch (Exception e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fecha de aplicación inválida (usar YYYY-MM-DD)");
            }
        }
        String withdrawalEndDate = withdrawalDays > 0 ? eventDate.plusDays(withdrawalDays).toString() : null;
        String eventType = (dto.event_type() != null && !dto.event_type().isBlank()) ? dto.event_type().trim().toLowerCase() : "tratamiento";
        String operator = (dto.operator_name() != null && !dto.operator_name().isBlank()) ? dto.operator_name().trim() : "Veterinario";
        String description = (dto.description() != null && !dto.description().isBlank())
                ? dto.description().trim()
                : String.format(Locale.US, "Aplicación individual de %s (%.2f %s)", supplyName, dose,
                    supplyOpt.get().get("unit_of_measure") != null ? supplyOpt.get().get("unit_of_measure") : "u");

        boolean stockDeducted = false;
        if (dto.warehouse_id() != null && !dto.warehouse_id().isBlank()) {
            Optional<Map<String, Object>> stockOpt = jdbcClient.sql(
                    "SELECT id, current_quantity FROM supply_stocks WHERE warehouse_id = ? AND supply_id = ?")
                    .params(dto.warehouse_id(), dto.supply_id())
                    .query().listOfRows().stream().findFirst();
            if (stockOpt.isPresent()) {
                double current = ((Number) stockOpt.get().get("current_quantity")).doubleValue();
                if (current >= dose) {
                    jdbcClient.sql("UPDATE supply_stocks SET current_quantity = ? WHERE id = ?")
                            .params(Math.round((current - dose) * 100.0) / 100.0, stockOpt.get().get("id"))
                            .update();
                    jdbcClient.sql("""
                        INSERT INTO supply_movements (id, warehouse_id, supply_id, movement_type, quantity, notes)
                        VALUES (?, ?, ?, 'consumo_animal', ?, ?)
                    """).params(UUID.randomUUID().toString(), dto.warehouse_id(), dto.supply_id(), -dose,
                            "Tratamiento individual caravana " + tagNumber).update();
                    stockDeducted = true;
                }
            }
        }

        String eventId = UUID.randomUUID().toString();
        jdbcClient.sql("""
            INSERT INTO animal_events (
                id, animal_id, event_type, event_date, supply_id, dose,
                withdrawal_end_date, warehouse_id, operator_name, description
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """).params(
                eventId, resolvedAnimalId, eventType, eventDate.toString(), dto.supply_id(), dose,
                withdrawalEndDate, dto.warehouse_id(), operator, description
        ).update();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", eventId);
        result.put("status", "success");
        result.put("animal_id", resolvedAnimalId);
        result.put("tag_number", tagNumber);
        result.put("supply_name", supplyName);
        result.put("dose", dose);
        result.put("event_date", eventDate.toString());
        result.put("withdrawal_days", withdrawalDays);
        result.put("withdrawal_end_date", withdrawalEndDate);
        result.put("stock_deducted", stockDeducted);
        return result;
    }

    public Map<String, Object> deleteAnimal(String animalId) {
        int deleted = jdbcClient.sql("DELETE FROM individual_animals WHERE id = ?").param(animalId).update();
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado");
        }
        return Map.of("status", "success", "message", "Animal eliminado");
    }

    public Map<String, Object> bulkDeleteAnimals(BulkAnimalDeleteRequest dto) {
        if (dto.animal_ids() == null || dto.animal_ids().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe seleccionar al menos un animal para eliminar");
        }

        int deletedCount = 0;
        boolean deduct = Boolean.TRUE.equals(dto.deduct_from_batch());

        for (String id : dto.animal_ids()) {
            if (deduct) {
                Optional<Map<String, Object>> aOpt = jdbcClient.sql("SELECT batch_id, tag_number FROM individual_animals WHERE id = ?")
                        .param(id)
                        .query()
                        .listOfRows()
                        .stream().findFirst();

                if (aOpt.isPresent()) {
                    String batchId = (String) aOpt.get().get("batch_id");
                    String tag = (String) aOpt.get().get("tag_number");
                    if (batchId != null) {
                        jdbcClient.sql("UPDATE livestock_batches SET head_count = MAX(0, head_count - 1), updated_at = datetime('now', 'localtime') WHERE id = ?")
                                .param(batchId)
                                .update();

                        jdbcClient.sql("""
                            INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, cause_reason, notes)
                            VALUES (?, ?, 'baja_individual', -1, 'Baja por eliminación de caravana', ?)
                        """).params(UUID.randomUUID().toString(), batchId, "Baja de animal con caravana " + tag).update();
                    }
                }
            }

            int count = jdbcClient.sql("DELETE FROM individual_animals WHERE id = ?").param(id).update();
            deletedCount += count;
        }

        return Map.of(
            "status", "success",
            "deleted_count", deletedCount,
            "deducted_from_batch", deduct
        );
    }
}
