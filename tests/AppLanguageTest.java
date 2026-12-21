package de.privat.fotopdf;

import java.io.File;
import java.util.*;
import java.util.regex.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

public final class AppLanguageTest {
    public static void main(String[] args) throws Exception {
        Locale swiss = Locale.forLanguageTag("de-CH");
        assert AppLanguage.resolve("", swiss).equals(swiss);
        assert AppLanguage.resolve("", Locale.UK).equals(Locale.UK);
        assert AppLanguage.resolve("", Locale.FRANCE).equals(Locale.ENGLISH);
        assert AppLanguage.resolve("en", swiss).equals(Locale.ENGLISH);
        assert AppLanguage.resolve("de", Locale.US).equals(Locale.GERMAN);

        Map<String,List<String>> en = signatures("values");
        Map<String,List<String>> de = signatures("values-de");
        assert en.equals(de) : "Missing translations or mismatched format arguments";
        assert en.containsKey("page_count.one") && en.containsKey("page_count.other");
        assert en.containsKey("language") && en.containsKey("system_default");
    }

    private static Map<String,List<String>> signatures(String folder) throws Exception {
        File source = new File("res/" + folder + "/strings.xml");
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(source);
        Map<String,List<String>> result = new TreeMap<>();
        Pattern format = Pattern.compile("%(?:[0-9]+\\$[ds]|%)");
        for (String tag : Arrays.asList("string","item")) {
            NodeList items = doc.getElementsByTagName(tag);
            for (int i=0; i<items.getLength(); i++) {
                Element element = (Element)items.item(i);
                String name = element.getAttribute("name");
                if ("item".equals(tag)) {
                    Element parent = (Element)element.getParentNode();
                    name = parent.getAttribute("name")+"."+element.getAttribute("quantity");
                }
                String text = element.getTextContent().trim();
                assert !text.isEmpty() : name;
                Matcher matcher = format.matcher(text);
                List<String> args = new ArrayList<>();
                while (matcher.find()) args.add(matcher.group());
                assert !matcher.replaceAll("").contains("%") : name;
                Collections.sort(args);
                assert result.put(name,args)==null : name;
            }
        }
        return result;
    }
}
