package com.condominio.backend.service;

import com.condominio.backend.model.RegistroAcceso;
import com.condominio.backend.repository.RegistroAccesoRepository;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class ReporteAccesoPdfService {

    private final RegistroAccesoRepository registroAccesoRepository;

    public ReporteAccesoPdfService(RegistroAccesoRepository registroAccesoRepository) {
        this.registroAccesoRepository = registroAccesoRepository;
    }

    public record RangoPeriodo(String periodo, LocalDateTime inicio, LocalDateTime fin) {}

    public RangoPeriodo resolverRango(String periodoRaw) {
        String periodo = (periodoRaw == null ? "diario" : periodoRaw.trim().toLowerCase(Locale.ROOT));
        LocalDate hoy = LocalDate.now();

        return switch (periodo) {
            case "semanal" -> new RangoPeriodo(
                    "semanal",
                    hoy.minusDays(6).atStartOfDay(),
                    hoy.atTime(23, 59, 59)
            );
            case "mensual" -> new RangoPeriodo(
                    "mensual",
                    hoy.withDayOfMonth(1).atStartOfDay(),
                    hoy.atTime(23, 59, 59)
            );
            default -> new RangoPeriodo(
                    "diario",
                    hoy.atStartOfDay(),
                    hoy.atTime(23, 59, 59)
            );
        };
    }

    @Transactional(readOnly = true)
    public byte[] generarPdf(String periodoRaw) {
        RangoPeriodo rango = resolverRango(periodoRaw);

        List<RegistroAcceso> registros = registroAccesoRepository.findAll().stream()
                .filter(r -> r.getFechaEntrada() != null
                        && !r.getFechaEntrada().isBefore(rango.inicio())
                        && !r.getFechaEntrada().isAfter(rango.fin()))
                .sorted(Comparator.comparing(RegistroAcceso::getFechaEntrada).reversed())
                .toList();

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.LETTER.rotate(), 28, 28, 28, 28);
            PdfWriter.getInstance(document, baos);
            document.open();

            Font tituloFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, new Color(24, 39, 75));
            Font subtituloFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
            Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, Color.BLACK);

            Paragraph titulo = new Paragraph("Reporte de Accesos - Condominios", tituloFont);
            titulo.setSpacingAfter(4f);
            document.add(titulo);

            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
            Paragraph meta = new Paragraph(
                    String.format(
                            "Periodo: %s | Rango: %s a %s | Total de registros: %d",
                            rango.periodo().toUpperCase(Locale.ROOT),
                            rango.inicio().format(fmt),
                            rango.fin().format(fmt),
                            registros.size()
                    ),
                    subtituloFont
            );
            meta.setSpacingAfter(12f);
            document.add(meta);

            PdfPTable table = new PdfPTable(7);
            table.setWidthPercentage(100f);
            table.setWidths(new float[]{1.2f, 2.2f, 1.8f, 1.5f, 1.5f, 2.2f, 1.2f});

            String[] columnas = {
                    "Unidad", "Visitante", "Empresa", "Tipo / Método", "Entrada", "Salida / Guardia", "Estado"
            };
            Color headerBg = new Color(33, 53, 85);

            for (String col : columnas) {
                PdfPCell cell = new PdfPCell(new Phrase(col, headerFont));
                cell.setBackgroundColor(headerBg);
                cell.setPadding(6f);
                cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                table.addCell(cell);
            }

            Color zebra = new Color(246, 248, 252);
            int idx = 0;
            for (RegistroAcceso r : registros) {
                Color rowBg = (idx++ % 2 == 1) ? zebra : Color.WHITE;

                // Ajusta getCodigoUnidad() si en tu clase Unidad el getter se llama getCodigo()
                String unidad = r.getUnidad() != null ? r.getUnidad().getCodigo() : "-";
                String visitante = r.getNombreVisitante() != null ? r.getNombreVisitante() : "-";
                String empresa = r.getEmpresaVisitante() != null ? r.getEmpresaVisitante() : "-";
                String tipoMetodo = (r.getTipoVisita() != null ? r.getTipoVisita() : "-")
                        + " / "
                        + (r.getMetodoAcceso() != null ? r.getMetodoAcceso() : "-");
                String entrada = r.getFechaEntrada() != null ? r.getFechaEntrada().format(fmt) : "-";

                String guardiaInfo = "";
                if (r.getGuardiaSalida() != null) {
                    guardiaInfo = " (Sal: " + r.getGuardiaSalida().getNombre() + ")";
                } else if (r.getGuardiaEntrada() != null) {
                    guardiaInfo = " (Ent: " + r.getGuardiaEntrada().getNombre() + ")";
                }

                String salidaGuardia = (r.getFechaSalida() != null ? r.getFechaSalida().format(fmt) : "Pendiente")
                        + guardiaInfo;
                String estado = r.getFechaSalida() == null ? "DENTRO" : "SALIO";

                String[] valores = {unidad, visitante, empresa, tipoMetodo, entrada, salidaGuardia, estado};
                for (String val : valores) {
                    PdfPCell c = new PdfPCell(new Phrase(val, cellFont));
                    c.setBackgroundColor(rowBg);
                    c.setPadding(5f);
                    table.addCell(c);
                }
            }

            document.add(table);
            document.close();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Error al generar el reporte PDF de accesos", e);
        }
    }
}
