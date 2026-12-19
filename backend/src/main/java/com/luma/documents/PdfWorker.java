package com.luma.documents;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import static com.luma.documents.TextChunks.*;

/** One bounded JVM per PDF. Only the binary page protocol goes to the original stdout. */
public final class PdfWorker extends PDFTextStripper {
    private final ArrayList<String> pages = new ArrayList<>();
    private final StringWriter buffer = new StringWriter();
    private int length;

    @Override
    protected void endPage(org.apache.pdfbox.pdmodel.PDPage page) throws IOException {
        super.endPage(page);
        length += buffer.getBuffer().length();
        if (length > MAX_TEXT) throw new Rejected("TEXT_LIMIT");
        pages.set(getCurrentPageNo() - 1, buffer.toString());
        buffer.getBuffer().setLength(0);
    }

    private void read(PDDocument pdf) throws IOException {
        if (pdf.isEncrypted()) throw new Rejected("PASSWORD_PROTECTED");
        int count = pdf.getNumberOfPages();
        if (count < 1) throw new Rejected("CORRUPT_PDF");
        if (count > MAX_PAGES) throw new Rejected("PAGE_LIMIT");
        for (int i = 0; i < count; i++) pages.add("");
        writeText(pdf, buffer);
    }

    public static void main(String[] args) throws IOException {
        var output = new DataOutputStream(System.out);
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        byte[] data = System.in.readAllBytes();
        try (var pdf = Loader.loadPDF(data)) {
            var reader = new PdfWorker();
            reader.read(pdf);
            output.writeInt(reader.pages.size());
            for (String page : reader.pages) {
                byte[] encoded = page.getBytes(StandardCharsets.UTF_8);
                output.writeInt(encoded.length);
                output.write(encoded);
            }
        } catch (InvalidPasswordException error) {
            reject(output, "PASSWORD_PROTECTED");
        } catch (Rejected error) {
            reject(output, error.getMessage());
        } catch (IOException | RuntimeException error) {
            reject(output, "CORRUPT_PDF");
        }
        output.flush();
    }

    private static void reject(DataOutputStream out, String code) throws IOException {
        out.writeInt(-1);
        out.writeUTF(code);
    }
}
