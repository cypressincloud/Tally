package com.example.budgetapp.util;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jxl.Cell;
import jxl.CellType;
import jxl.DateCell;
import jxl.NumberCell;
import jxl.Sheet;
import jxl.Workbook;
import jxl.WorkbookSettings;

/**
 * 轻量级 Excel 读取器（替代臃肿的 Apache POI 15MB+ 依赖）：
 * - .xlsx (OOXML ZIP)：基于系统内置 ZipInputStream + XmlPullParser 零依赖解析；
 * - .xls  (OLE2 BIFF8)：基于轻量 jxl (~700 KB) 解析。
 */
public final class SimpleExcelReader {

    private SimpleExcelReader() {
    }

    public static List<List<String>> readFirstSheet(InputStream in) throws Exception {
        if (in == null) {
            throw new IOException("Empty input stream");
        }
        byte[] bytes = readAllBytes(in);
        if (bytes.length < 4) {
            throw new IOException("File too small to be an Excel workbook");
        }
        // ZIP / OOXML (.xlsx): 50 4B
        if (bytes[0] == 0x50 && bytes[1] == 0x4B) {
            return readXlsx(bytes);
        }
        // OLE2 Compound Document (.xls): D0 CF 11 E0
        if ((bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
                && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0) {
            return readXls(bytes);
        }
        throw new IOException("Unsupported Excel file signature");
    }

    public static String cellAt(List<String> row, int idx) {
        if (row == null || idx < 0 || idx >= row.size()) return "";
        String v = row.get(idx);
        return v == null ? "" : v;
    }

    // ==================== .xls (JXL) ====================
    private static List<List<String>> readXls(byte[] bytes) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        WorkbookSettings settings = new WorkbookSettings();
        settings.setSuppressWarnings(true);
        settings.setEncoding("UTF-8");

        SimpleDateFormat utcDateFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        utcDateFmt.setTimeZone(TimeZone.getTimeZone("UTC"));

        Workbook wb = null;
        try {
            wb = Workbook.getWorkbook(new ByteArrayInputStream(bytes), settings);
            if (wb.getNumberOfSheets() <= 0) return rows;
            Sheet sheet = wb.getSheet(0);
            int numRows = sheet.getRows();
            int numCols = sheet.getColumns();
            for (int r = 0; r < numRows; r++) {
                List<String> row = new ArrayList<>(numCols);
                for (int c = 0; c < numCols; c++) {
                    Cell cell = sheet.getCell(c, r);
                    if (cell == null) {
                        row.add("");
                    } else if (cell.getType() == CellType.DATE) {
                        Date d = ((DateCell) cell).getDate();
                        row.add(d != null ? utcDateFmt.format(d) : "");
                    } else if (cell.getType() == CellType.NUMBER) {
                        row.add(String.valueOf(((NumberCell) cell).getValue()));
                    } else {
                        String txt = cell.getContents();
                        row.add(txt != null ? txt.trim() : "");
                    }
                }
                rows.add(row);
            }
        } finally {
            if (wb != null) {
                try {
                    wb.close();
                } catch (Throwable ignored) {
                }
            }
        }
        return rows;
    }

    // ==================== .xlsx (Zero-dep Zip + XmlPullParser) ====================
    private static List<List<String>> readXlsx(byte[] bytes) throws Exception {
        byte[] sharedStringsBytes = null;
        byte[] stylesBytes = null;
        byte[] sheetBytes = null;
        String firstSheetName = null;

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                String lower = name != null ? name.toLowerCase(Locale.ROOT) : "";
                if ("xl/sharedstrings.xml".equals(lower)) {
                    sharedStringsBytes = readAllBytes(zis);
                } else if ("xl/styles.xml".equals(lower)) {
                    stylesBytes = readAllBytes(zis);
                } else if ("xl/worksheets/sheet1.xml".equals(lower)) {
                    sheetBytes = readAllBytes(zis);
                    firstSheetName = lower;
                } else if (sheetBytes == null && lower.startsWith("xl/worksheets/sheet") && lower.endsWith(".xml")) {
                    if (firstSheetName == null || lower.compareTo(firstSheetName) < 0) {
                        sheetBytes = readAllBytes(zis);
                        firstSheetName = lower;
                    }
                }
                zis.closeEntry();
            }
        }

        if (sheetBytes == null) {
            throw new IOException("No worksheet found in xlsx archive");
        }

        List<String> sharedStrings = (sharedStringsBytes != null)
                ? parseSharedStrings(sharedStringsBytes)
                : new ArrayList<>();
        Set<Integer> dateStyleIndices = (stylesBytes != null)
                ? parseDateStyleIndices(stylesBytes)
                : new HashSet<>();

        return parseSheetXml(sheetBytes, sharedStrings, dateStyleIndices);
    }

    private static List<String> parseSharedStrings(byte[] xmlBytes) throws Exception {
        List<String> list = new ArrayList<>();
        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(new ByteArrayInputStream(xmlBytes), "UTF-8");
        int event = parser.getEventType();
        StringBuilder sb = null;
        boolean inT = false;

        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("si".equals(tag)) {
                    sb = new StringBuilder();
                } else if ("t".equals(tag) && sb != null) {
                    inT = true;
                }
            } else if (event == XmlPullParser.TEXT) {
                if (inT && sb != null) {
                    sb.append(parser.getText());
                }
            } else if (event == XmlPullParser.END_TAG) {
                String tag = parser.getName();
                if ("t".equals(tag)) {
                    inT = false;
                } else if ("si".equals(tag) && sb != null) {
                    list.add(sb.toString());
                    sb = null;
                }
            }
            event = parser.next();
        }
        return list;
    }

    private static Set<Integer> parseDateStyleIndices(byte[] xmlBytes) {
        Set<Integer> dateStyles = new HashSet<>();
        Map<Integer, String> customNumFmts = new HashMap<>();
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(new ByteArrayInputStream(xmlBytes), "UTF-8");
            int event = parser.getEventType();
            boolean inCellXfs = false;
            int xfIndex = 0;

            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if ("numFmt".equals(tag)) {
                        String idStr = parser.getAttributeValue(null, "numFmtId");
                        String code = parser.getAttributeValue(null, "formatCode");
                        if (idStr != null && code != null) {
                            try {
                                customNumFmts.put(Integer.parseInt(idStr), code);
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    } else if ("cellXfs".equals(tag)) {
                        inCellXfs = true;
                        xfIndex = 0;
                    } else if ("xf".equals(tag) && inCellXfs) {
                        String idStr = parser.getAttributeValue(null, "numFmtId");
                        if (idStr != null) {
                            try {
                                int fmtId = Integer.parseInt(idStr);
                                if (isExcelDateFormat(fmtId, customNumFmts.get(fmtId))) {
                                    dateStyles.add(xfIndex);
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        xfIndex++;
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    if ("cellXfs".equals(parser.getName())) {
                        inCellXfs = false;
                    }
                }
                event = parser.next();
            }
        } catch (Throwable ignored) {
        }
        return dateStyles;
    }

    private static boolean isExcelDateFormat(int fmtId, String customCode) {
        if ((fmtId >= 14 && fmtId <= 22) || (fmtId >= 45 && fmtId <= 47)) {
            return true;
        }
        if (customCode == null || customCode.isEmpty()) return false;
        String lower = customCode.toLowerCase(Locale.ROOT);
        // 去掉引号内文字和颜色方括号
        lower = lower.replaceAll("\"[^\"]*\"", "").replaceAll("\\[[^\\]]*\\]", "");
        return lower.contains("yy") || lower.contains("dd") || (lower.contains("hh") && lower.contains("mm"));
    }

    private static List<List<String>> parseSheetXml(
            byte[] xmlBytes,
            List<String> sharedStrings,
            Set<Integer> dateStyleIndices
    ) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(new ByteArrayInputStream(xmlBytes), "UTF-8");
        int event = parser.getEventType();

        List<String> currentRow = null;
        int currentCol = -1;
        String cellType = null;
        int cellStyle = -1;
        boolean inV = false;
        boolean inIsT = false;
        StringBuilder valueBuf = new StringBuilder();

        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("row".equals(tag)) {
                    currentRow = new ArrayList<>();
                    currentCol = -1;
                } else if ("c".equals(tag) && currentRow != null) {
                    String ref = parser.getAttributeValue(null, "r");
                    int parsedCol = parseColumnIndex(ref);
                    currentCol = (parsedCol >= 0) ? parsedCol : (currentCol + 1);
                    cellType = parser.getAttributeValue(null, "t");
                    String sAttr = parser.getAttributeValue(null, "s");
                    cellStyle = -1;
                    if (sAttr != null) {
                        try {
                            cellStyle = Integer.parseInt(sAttr);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    valueBuf.setLength(0);
                } else if ("v".equals(tag)) {
                    inV = true;
                } else if ("t".equals(tag) && "inlineStr".equals(cellType)) {
                    inIsT = true;
                }
            } else if (event == XmlPullParser.TEXT) {
                if (inV || inIsT) {
                    valueBuf.append(parser.getText());
                }
            } else if (event == XmlPullParser.END_TAG) {
                String tag = parser.getName();
                if ("v".equals(tag)) {
                    inV = false;
                } else if ("t".equals(tag)) {
                    inIsT = false;
                } else if ("c".equals(tag) && currentRow != null) {
                    String raw = valueBuf.toString();
                    String resolved = resolveCellValue(raw, cellType, cellStyle, sharedStrings, dateStyleIndices, dateFmt);
                    while (currentRow.size() < currentCol) {
                        currentRow.add("");
                    }
                    if (currentRow.size() == currentCol) {
                        currentRow.add(resolved);
                    } else {
                        currentRow.set(currentCol, resolved);
                    }
                    cellType = null;
                    cellStyle = -1;
                } else if ("row".equals(tag) && currentRow != null) {
                    rows.add(currentRow);
                    currentRow = null;
                }
            }
            event = parser.next();
        }
        return rows;
    }

    private static String resolveCellValue(
            String raw,
            String cellType,
            int cellStyle,
            List<String> sharedStrings,
            Set<Integer> dateStyleIndices,
            SimpleDateFormat dateFmt
    ) {
        if (raw == null || raw.isEmpty()) return "";
        if ("s".equals(cellType)) {
            try {
                int idx = Integer.parseInt(raw.trim());
                if (idx >= 0 && idx < sharedStrings.size()) {
                    return sharedStrings.get(idx).trim();
                }
            } catch (NumberFormatException ignored) {
            }
            return "";
        }
        if ("inlineStr".equals(cellType) || "str".equals(cellType)) {
            return raw.trim();
        }
        if ("b".equals(cellType)) {
            return "1".equals(raw.trim()) ? "true" : "false";
        }
        if ("e".equals(cellType)) {
            return "";
        }
        // Numeric (default)
        String trimmed = raw.trim();
        if (dateStyleIndices.contains(cellStyle)) {
            try {
                double serial = Double.parseDouble(trimmed);
                Date d = excelSerialToDate(serial);
                if (d != null) return dateFmt.format(d);
            } catch (NumberFormatException ignored) {
            }
        }
        return trimmed;
    }

    private static Date excelSerialToDate(double serial) {
        if (serial < 1.0) return null;
        int wholeDays = (int) Math.floor(serial);
        int millisInDay = (int) Math.round((serial - wholeDays) * 86400000.0);
        // Excel 1900 date system: day 1 = 1900-01-01, with bogus leap day 1900-02-29 (day 60)
        int offset = wholeDays < 61 ? -1 : -2;
        Calendar cal = Calendar.getInstance();
        cal.set(1900, Calendar.JANUARY, 1, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_YEAR, wholeDays + offset);
        cal.add(Calendar.MILLISECOND, millisInDay);
        return cal.getTime();
    }

    private static int parseColumnIndex(String cellRef) {
        if (cellRef == null || cellRef.isEmpty()) return -1;
        int col = 0;
        boolean found = false;
        for (int i = 0; i < cellRef.length(); i++) {
            char ch = cellRef.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                col = col * 26 + (ch - 'A' + 1);
                found = true;
            } else if (ch >= 'a' && ch <= 'z') {
                col = col * 26 + (ch - 'a' + 1);
                found = true;
            } else {
                break;
            }
        }
        return found ? (col - 1) : -1;
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
