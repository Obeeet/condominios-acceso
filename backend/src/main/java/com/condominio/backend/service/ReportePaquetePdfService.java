package com.condominio.backend.service;

import com.condominio.backend.model.Paquete;
import com.condominio.backend.repository.PaqueteRepository;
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
import java.util.List;
import java.util.Locale;

@Service
public class ReportePaquetePdfService {

    private final PaqueteRepository paqueteRepository;

    public ReportePaquetePdfService(PaqueteRepository paqueteRepository) {
        this.paqueteRepository = paqueteRepository;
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
        List<Paquete> paquetes = paqueteRepository.findByFechaRecepcionBetweenOrderByFechaRecepcionDesc(
                rango.inicio(),
                rango.fin()
        );

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.LETTER.rotate(), 28, 28, 28, 28);
            PdfWriter.getInstance(document, baos);
            document.open();

            Font tituloFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, new Color(24, 39, 75));
            Font subtituloFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
            Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, Color.BLACK);

            Paragraph titulo = new Paragraph("Reporte de Paquetería en Caseta - Condominios", tituloFont);
            titulo.setSpacingAfter(4f);
            document.add(titulo);

            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
            long enCaseta = paquetes.stream().filter(p -> "EN_CASETA".equals(p.getEstado())).count();
            long entregados = paquetes.stream().filter(p -> "ENTREGADO".equals(p.getEstado())).count();

            Paragraph meta = new Paragraph(
                    String.format(
                            "Periodo: %s | Rango: %s a %s | Total: %d (En caseta: %d | Entregados: %d)",
                            rango.periodo().toUpperCase(Locale.ROOT),
                            rango.inicio().format(fmt),
                            rango.fin().format(fmt),
                            paquetes.size(),
                            enCaseta,
                            entregados
                    ),
                    subtituloFont
            );
            meta.setSpacingAfter(12f);
            document.add(meta);

            PdfPTable table = new PdfPTable(7);
            table.setWidthPercentage(100f);
            table.setWidths(new float[]{1.1f, 1.9f, 2.5f, 1.5f, 1.5f, 2.3f, 1.1f});

            String[] columnas = {
                    "Unidad", "Empresa / Guía", "Descripción", "Destinatario", "Recepción", "Entrega / Recibió", "Estado"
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
            for (Paquete p : paquetes) {
                Color rowBg = (idx++ % 2 == 1) ? zebra : Color.WHITE;

                String unidad = p.getUnidad() != null ? p.getUnidad().getCodigo() : "-";
                String empresaGuia = (p.getEmpresa() != null ? p.getEmpresa() : "-")
                        + (p.getCodigoRastreo() != null && !p.getCodigoRastreo().isBlank()
                        ? " / " + p.getCodigoRastreo()
                        : "");
                String descripcion = p.getDescripcion() != null ? p.getDescripcion() : "-";
                String destinatario = p.getDestinatario() != null ? p.getDestinatario() : "-";
                String recepcion = p.getFechaRecepcion() != null ? p.getFechaRecepcion().format(fmt) : "-";

                String entregaRecibio;
                if (p.getFechaEntrega() != null) {
                    String quien = p.getRecibidoPor() != null ? " (" + p.getRecibidoPor() + ")" : "";
                    entregaRecibio = p.getFechaEntrega().format(fmt) + quien;
                } else {
                    entregaRecibio = "Pendiente";
                }
                String estado = p.getEstado() != null ? p.getEstado() : "-";

                String[] valores = {unidad, empresaGuia, descripcion, destinatario, recepcion, entregaRecibio, estado};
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
            throw new IllegalStateException("Error al generar el reporte PDF de paquetería", e);
        }
    }
}
