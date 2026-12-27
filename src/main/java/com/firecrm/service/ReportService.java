package com.firecrm.service;

import com.firecrm.db.Database;
import com.firecrm.model.M;
import com.firecrm.util.Fmt;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperPrintManager;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.export.JRPdfExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** تولید و چاپ فاکتور رسمی با JasperReports (کاملاً آفلاین) */
public final class ReportService {

    private static volatile boolean fontsLoaded = false;
    private static JasperReport compiled;

    private ReportService() {}

    private static void init() {
        if (fontsLoaded) return;
        synchronized (ReportService.class) {
            if (fontsLoaded) return;
            // ثبت فونت فارسی در JVM برای نمایش/اندازه‌گیری متن
            try {
                java.awt.GraphicsEnvironment ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment();
                for (String f : new String[]{"/fonts/Vazirmatn-Regular.ttf", "/fonts/Vazirmatn-Bold.ttf",
                        "/fonts/Vazirmatn-FD-Regular.ttf", "/fonts/Vazirmatn-FD-Bold.ttf"}) {
                    try (java.io.InputStream is = ReportService.class.getResourceAsStream(f)) {
                        if (is != null) ge.registerFont(java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, is));
                    }
                }
            } catch (Throwable t) {
                System.err.println("هشدار: ثبت فونت فارسی در JVM ناموفق: " + t);
            }
            fontsLoaded = true;
        }
    }

    private static JasperReport template() {
        init();
        if (compiled != null) return compiled;
        try (InputStream is = ReportService.class.getResourceAsStream("/report/invoice.jrxml")) {
            compiled = JasperCompileManager.compileReport(is);
            return compiled;
        } catch (Exception e) {
            throw new RuntimeException("خطا در آماده‌سازی قالب فاکتور: " + e.getMessage(), e);
        }
    }

    private static Map<String, Object> buildParams(M.Invoice inv, List<M.InvoiceItem> items) {
        Map<String, String> st = new HashMap<>();
        for (Map<String, Object> r : Database.rows("SELECT key,value FROM settings")) {
            st.put(String.valueOf(r.get("key")), r.get("value") == null ? "" : String.valueOf(r.get("value")));
        }
        Map<String, Object> p = new HashMap<>();
        p.put("invoiceTitle", inv.isProforma() ? "پیش‌فاکتور فروش" : "فاکتور فروش");
        p.put("invoiceNumber", inv.number);
        p.put("invoiceDate", inv.dateJ);
        p.put("storeName", st.getOrDefault("store_name", ""));
        p.put("storePhone", st.getOrDefault("store_phone", ""));
        p.put("storeAddress", st.getOrDefault("store_address", ""));
        p.put("economicCode", st.getOrDefault("store_economic_code", ""));
        Map<String, Object> cust = inv.customerId > 0
                ? Database.row("SELECT * FROM customers WHERE id=?", inv.customerId) : null;
        p.put("customerName", cust != null ? String.valueOf(cust.get("full_name"))
                + (cust.get("company") != null && !String.valueOf(cust.get("company")).isBlank()
                   ? " (" + cust.get("company") + ")" : "") : "مشتری متفرقه");
        p.put("customerPhone", cust != null && cust.get("phone") != null ? String.valueOf(cust.get("phone")) : "-");
        p.put("customerAddress", cust != null && cust.get("address") != null ? String.valueOf(cust.get("address")) : "");
        p.put("subtotal", Fmt.money(inv.subtotal));
        p.put("discount", Fmt.money(inv.discount));
        p.put("taxRate", String.valueOf(inv.taxRate));
        p.put("taxAmount", Fmt.money(inv.taxAmount));
        p.put("total", Fmt.money(inv.total));
        p.put("paid", Fmt.money(inv.paid));
        p.put("balance", Fmt.money(inv.balance));
        p.put("notesStr", inv.notes == null || inv.notes.isBlank() ? "-" : inv.notes);
        String logo = "/img/logo_invoice.png";
        try {
            p.put("logoPath", ReportService.class.getResource(logo) != null
                    ? ReportService.class.getResource(logo).toString() : "");
        } catch (Exception e) { p.put("logoPath", ""); }
        return p;
    }

    private static JRMapCollectionDataSource itemSource(List<M.InvoiceItem> items) {
        Collection<Map<String, ?>> rows = new ArrayList<>();
        for (M.InvoiceItem it : items) {
            Map<String, Object> m = new HashMap<>();
            m.put("name", it.name == null ? "" : it.name);
            m.put("qty", String.valueOf(it.qty));
            m.put("unit", "");
            m.put("unitPrice", Fmt.money(it.unitPrice));
            m.put("lineTotal", Fmt.money(it.lineTotal));
            rows.add(m);
        }
        return new JRMapCollectionDataSource(rows);
    }

    public static JasperPrint fill(M.Invoice inv, List<M.InvoiceItem> items) {
        try {
            init();
            Collection<Map<String, ?>> rows = new ArrayList<>();
            for (M.InvoiceItem it : items) {
                Map<String, Object> m = new HashMap<>();
                m.put("name", it.name == null ? "" : it.name);
                m.put("qty", String.valueOf(it.qty));
                m.put("unit", "");
                m.put("unitPrice", Fmt.money(it.unitPrice));
                m.put("lineTotal", Fmt.money(it.lineTotal));
                rows.add(m);
            }
            JRMapCollectionDataSource ds = new JRMapCollectionDataSource(rows);
            return JasperFillManager.getInstance(DefaultJasperReportsContext.getInstance())
                    .fill(template(), buildParams(inv, items), rows.isEmpty() ? new JREmptyDataSource() : ds);
        } catch (Exception e) {
            throw new RuntimeException("خطا در تولید فاکتور: " + e.getMessage(), e);
        }
    }

    /** خروجی PDF فاکتور */
    public static String exportPdf(M.Invoice inv, List<M.InvoiceItem> items, File dest) {
        try {
            init();
            JasperPrint jp = fill(inv, items);
            JRPdfExporter exporter = new JRPdfExporter();
            exporter.setExporterInput(new SimpleExporterInput(jp));
            exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(dest));
            exporter.exportReport();
            AuthService.log("خروجی PDF", "فاکتور " + inv.number + " در " + dest.getName());
            return dest.getAbsolutePath();
        } catch (Exception e) {
            throw new RuntimeException("خطا در تولید PDF: " + e.getMessage(), e);
        }
    }

    /** چاپ مستقیم با نمایش دیالوگ انتخاب چاپگر */
    public static void print(M.Invoice inv, List<M.InvoiceItem> items) {
        try {
            init();
            JasperPrint jp = fill(inv, items);
            JasperPrintManager.printReport(jp, true);
            AuthService.log("چاپ فاکتور", "چاپ فاکتور " + inv.number);
        } catch (Exception e) {
            throw new RuntimeException("خطا در چاپ: " + e.getMessage(), e);
        }
    }

    /** پیش‌نمایش فاکتور در پنجره جداگانه */
    public static void preview(M.Invoice inv, List<M.InvoiceItem> items) {
        try {
            init();
            JasperPrint jp = fill(inv, items);
            net.sf.jasperreports.view.JasperViewer.viewReport(jp, false);
        } catch (Throwable t) {
            throw new RuntimeException("خطا در پیش‌نمایش: " + t.getMessage(), t);
        }
    }
}
