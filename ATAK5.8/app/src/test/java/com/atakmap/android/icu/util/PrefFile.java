package com.atakmap.android.icu.util;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Loads the {@code icu_video_prefs} block of an ATAK {@code .pref} file into a
 * {@link FakeSharedPreferences}, storing each entry as the type its {@code class}
 * attribute declares, as ATAK's importer does. A value that does not parse as the
 * declared type is stored as the raw string (the case PrefReader has to tolerate).
 * This is a test approximation of ATAK's importer, not a copy of it.
 */
final class PrefFile {

    private PrefFile() {}

    static FakeSharedPreferences load(String xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document doc = f.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        FakeSharedPreferences sp = new FakeSharedPreferences();
        NodeList blocks = doc.getElementsByTagName("preference");
        for (int i = 0; i < blocks.getLength(); i++) {
            Element block = (Element) blocks.item(i);
            if (!PrefKeys.FILE.equals(block.getAttribute("name"))) continue;
            NodeList entries = block.getElementsByTagName("entry");
            for (int j = 0; j < entries.getLength(); j++) {
                Element e = (Element) entries.item(j);
                sp.put(e.getAttribute("key"), typed(e.getAttribute("class"), e.getTextContent()));
            }
        }
        return sp;
    }

    static FakeSharedPreferences load(File file) throws Exception {
        return load(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }

    private static Object typed(String cls, String text) {
        try {
            switch (cls) {
                case "class java.lang.Integer": return Integer.valueOf(text.trim());
                case "class java.lang.Long":    return Long.valueOf(text.trim());
                case "class java.lang.Float":   return Float.valueOf(text.trim());
                case "class java.lang.Boolean": return Boolean.valueOf(text.trim());
                default:                        return text;
            }
        } catch (NumberFormatException e) {
            return text;
        }
    }
}
