package de.privat.fotopdf;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A4 scans with one JPEG per page. Copy JPEG bytes directly to avoid re-encoding. */
final class JpegPdf {
    static final class TextLine {
        final String value;
        final int left, top, right, bottom;
        TextLine(String value, int left, int top, int right, int bottom) {
            this.value = value;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    static final class Page {
        final File file;
        final int width, height;
        final List<TextLine> lines;
        Page(File file, int width, int height) {
            this(file, width, height, Collections.emptyList());
        }

        Page(File file, int width, int height, List<TextLine> lines) {
            this.file=file;
            this.width=width;
            this.height=height;
            this.lines=lines;
        }
    }

    private final OutputStream out;
    private final List<Long> offsets=new ArrayList<>();
    private long position;

    JpegPdf(OutputStream out) { this.out=out; }

    private void text(String s) throws IOException {
        byte[] bytes=s.getBytes(StandardCharsets.ISO_8859_1);
        out.write(bytes);
        position+=bytes.length;
    }

    private void begin() throws IOException {
        offsets.add(position);
        text(offsets.size()+" 0 obj\n");
    }

    void write(List<Page> pages, int sheetWidth, int sheetHeight, int margin) throws IOException {
        if (pages.isEmpty()) throw new IOException("No pages");
        text("%PDF-1.4\n%âãÏÓ\n");
        begin();
        text("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        begin();
        text("<< /Type /Pages /Count "+pages.size()+" /Kids [");
        for (int i=0;i<pages.size();i++) text((3+i*3)+" 0 R ");
        text("] >>\nendobj\n");
        int font = 3 + pages.size()*3;
        boolean searchable = pages.stream().anyMatch(page -> !page.lines.isEmpty());
        byte[] buffer=new byte[65536];
        for (Page p:pages) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            int w=sheetWidth>0 ? sheetWidth : (p.width>p.height ? 842 : 595);
            int h=sheetHeight>0 ? sheetHeight : (p.width>p.height ? 595 : 842);
            double scale=Math.min((w-2.0*margin)/p.width,(h-2.0*margin)/p.height);
            if (scale<=0 || p.file.length()==0) throw new IOException("Invalid page");
            double iw=p.width*scale, ih=p.height*scale;
            String commands=String.format(Locale.ROOT,"q %.3f 0 0 %.3f %.3f %.3f cm /Photo Do Q\n",
                iw,ih,(w-iw)/2,(h-ih)/2);
            if (!p.lines.isEmpty()) commands += textLayer(p, scale, (w-iw)/2, (h-ih)/2);
            begin();
            int id=offsets.size();
            text("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 "+w+" "+h+"] /Resources << /XObject << /Photo "+
                (id+2)+" 0 R >> "+(searchable ? "/Font << /OCR "+font+" 0 R >> " : "")+">> /Contents "+(id+1)+" 0 R >>\nendobj\n");
            begin();
            text("<< /Length "+commands.length()+" >>\nstream\n"+commands+"endstream\nendobj\n");
            begin();
            text("<< /Type /XObject /Subtype /Image /Width "+p.width+" /Height "+p.height+
                " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "+p.file.length()+" >>\nstream\n");
            try (InputStream input=new FileInputStream(p.file)) {
                int n;
                while ((n=input.read(buffer))!=-1) {
                    out.write(buffer,0,n);
                    position+=n;
                }
            }
            text("\nendstream\nendobj\n");
        }
        if (searchable) {
            begin();
            text("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n");
        }
        long start=position;
        text("xref\n0 "+(offsets.size()+1)+"\n0000000000 65535 f \n");
        for (long offset:offsets) text(String.format(Locale.ROOT,"%010d 00000 n \n",offset));
        text("trailer\n<< /Size "+(offsets.size()+1)+" /Root 1 0 R >>\nstartxref\n"+start+"\n%%EOF\n");
    }

    private String textLayer(Page page, double scale, double x, double y) {
        StringBuilder commands = new StringBuilder("BT 3 Tr ");
        for (TextLine line : page.lines) {
            if (line.value.isEmpty()) continue;
            // Encode to an ASCII hex string so recognized punctuation cannot affect the PDF syntax.
            StringBuilder hex = new StringBuilder();
            for (byte b : line.value.getBytes(java.nio.charset.Charset.forName("windows-1252"))) {
                hex.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            }
            double height = Math.max(1, (line.bottom-line.top)*scale);
            double width = (line.right-line.left)*scale;
            double stretch = width / Math.max(1, height*line.value.length()*.5);
            double baseline = y + (page.height-line.bottom)*scale + height*.12;
            commands.append(String.format(Locale.ROOT, "/OCR %.3f Tf %.3f 0 0 1 %.3f %.3f Tm <%s> Tj\n",
                height, stretch, x + line.left*scale, baseline, hex));
        }
        return commands.append("ET\n").toString();
    }
}
