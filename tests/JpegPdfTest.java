package de.privat.fotopdf;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

public final class JpegPdfTest {
    public static void main(String[] args) throws Exception {
        File image=File.createTempFile("page",".jpg");
        try {
            BufferedImage page=new BufferedImage(120,180,BufferedImage.TYPE_INT_RGB);
            ImageIO.write(page,"jpg",image);
            List<JpegPdf.Page> pages=Arrays.asList(new JpegPdf.Page(image,120,180),
                new JpegPdf.Page(image,180,120));
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            new JpegPdf(out).write(pages,0,0,12);
            String pdf=new String(out.toByteArray(),StandardCharsets.ISO_8859_1);
            assert pdf.contains("/Count 2");
            assert pdf.contains("/MediaBox [0 0 595 842]");
            assert pdf.contains("/MediaBox [0 0 842 595]");
            assert pdf.contains(new String(Files.readAllBytes(image.toPath()),StandardCharsets.ISO_8859_1));
            int xref=Integer.parseInt(pdf.split("startxref\n")[1].split("\n")[0]);
            assert pdf.startsWith("xref\n0 9",xref);
            String[] lines=pdf.substring(xref).split("\n");
            for (int i=1;i<=8;i++) {
                int position=Integer.parseInt(lines[i+2].substring(0,10));
                assert pdf.startsWith(i+" 0 obj",position);
            }
            out.reset();
            new JpegPdf(out).write(pages.subList(0,1),612,792,18);
            pdf=new String(out.toByteArray(),StandardCharsets.ISO_8859_1);
            assert pdf.contains("/Count 1") && pdf.contains("/MediaBox [0 0 612 792]");
        } finally { image.delete(); }
    }
}
