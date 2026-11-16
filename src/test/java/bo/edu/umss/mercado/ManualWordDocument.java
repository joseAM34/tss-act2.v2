package bo.edu.umss.mercado;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Documento de uso editable; todas las imágenes provienen del recorrido ficticio. */
final class ManualWordDocument {
    private ManualWordDocument() {}

    static void write(Path directory, String title, String introduction,
                      List<Map<String, String>> steps, String limits) throws IOException {
        StringBuilder body = new StringBuilder(paragraph(title, true) + paragraph(introduction, false));
        StringBuilder relationships = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?><Relationships xmlns='http://schemas.openxmlformats.org/package/2006/relationships'>");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(directory.resolve("MANUAL_USUARIO.docx")))) {
            entry(zip, "[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Default Extension="png" ContentType="image/png"/>
                <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>
                """);
            entry(zip, "_rels/.rels", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="document" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>
                """);
            for (int i = 0; i < steps.size(); i++) {
                int n = i + 1;
                Map<String, String> step = steps.get(i);
                body.append("<w:p><w:r><w:br w:type='page'/></w:r></w:p>")
                    .append(paragraph(n + ". " + step.get("titulo"), true))
                    .append(paragraph(step.get("instrucciones"), false));
                String image = "image" + n + ".png";
                var dimensions = javax.imageio.ImageIO.read(directory.resolve(step.get("captura")).toFile());
                long width = Math.min(5943600L, 6500000L * dimensions.getWidth() / dimensions.getHeight());
                long height = width * dimensions.getHeight() / dimensions.getWidth();
                relationships.append("<Relationship Id='image").append(n)
                    .append("' Type='http://schemas.openxmlformats.org/officeDocument/2006/relationships/image' Target='media/")
                    .append(image).append("'/>");
                body.append("""
                    <w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">
                    <wp:extent cx="%d" cy="%d"/>
                    <wp:docPr id="%d" name="Captura %d" descr="%s"/>
                    <a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                    <pic:pic><pic:nvPicPr><pic:cNvPr id="0" name="%s"/><pic:cNvPicPr/></pic:nvPicPr>
                    <pic:blipFill><a:blip r:embed="image%d"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
                    <pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="%d" cy="%d"/></a:xfrm>
                    <a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>
                    </a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>
                    """.formatted(width, height, n, n, xml(step.get("titulo")), image, n, width, height));
                zip.putNextEntry(new ZipEntry("word/media/" + image));
                Files.copy(directory.resolve(step.get("captura")), zip);
                zip.closeEntry();
            }
            body.append("<w:p><w:r><w:br w:type='page'/></w:r></w:p>")
                .append(paragraph("Alcance y límites", true)).append(paragraph(limits, false));
            relationships.append("</Relationships>");
            entry(zip, "word/_rels/document.xml.rels", relationships.toString());
            entry(zip, "word/document.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
                xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><w:body>
                """ + body + "<w:sectPr><w:pgSz w:w='11906' w:h='16838'/><w:pgMar w:top='850' w:right='850' w:bottom='850' w:left='850'/></w:sectPr></w:body></w:document>");
        }
    }

    private static String paragraph(String text, boolean heading) {
        return "<w:p><w:pPr><w:spacing w:after='180'/></w:pPr><w:r><w:rPr>"
            + (heading ? "<w:b/><w:sz w:val='32'/>" : "<w:sz w:val='22'/>")
            + "</w:rPr><w:t xml:space='preserve'>" + xml(text) + "</w:t></w:r></w:p>";
    }
    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }
    private static void entry(ZipOutputStream zip, String name, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
