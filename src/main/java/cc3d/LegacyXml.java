package cc3d;

import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Cell Counter X2 interchange data, in file order. No ImageJ or session side effects. */
record LegacyXml(String filename, int width, int height, int currentIndex, List<Source> sources) {
    record Point(int x, int y, int z) {}
    record Source(int id, String name, Color color, boolean visible, List<Point> points) {}

    static LegacyXml read(InputStream stream) throws IOException {
        Element root;
        try {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            root = builder.parse(stream).getDocumentElement();
        } catch (ParserConfigurationException | SAXException ex) {
            throw new IOException("Cannot read Cell Counter X XML. " + ex.getMessage(), ex);
        }
        if (!root.getTagName().equals("CellCounterX_Marker_File")) {
            throw new IllegalArgumentException("Expected a Cell Counter X marker file.");
        }

        Element info = one(root, "Image_Properties");
        String filename = text(info, "Image_Filename");
        int width = number(info, "Width"), height = number(info, "Height");
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid image dimensions.");
        var names = new HashMap<Integer, String>();
        for (Element mappings : children(root, "Mapping_Data")) {
            for (Element mapping : children(mappings, "Mapping")) {
                int id = number(mapping, "MMarker_Type");
                String label = text(mapping, "MValue");
                if (names.putIfAbsent(id, label) != null) {
                    throw new IllegalArgumentException("Duplicate mapping for type " + id);
                }
            }
        }

        Element data = one(root, "Marker_Data");
        // X2 writes Vector.indexOf(currentMarkerVector), independently of the type IDs.
        int current = children(data, "Current_Type").isEmpty() ? -1 : number(data, "Current_Type");
        var sources = new ArrayList<Source>();
        var ids = new HashSet<Integer>();
        int total = 0;
        for (Element type : children(data, "Marker_Type")) {
            int id = number(type, "Type");
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate marker type " + id);
            String name = names.getOrDefault(id, "");
            if (name.isEmpty()) name = "Type " + id;
            String color = text(type, "Color");
            String visible = text(type, "Visible");
            if (!color.matches("#[0-9a-fA-F]{6}") || !visible.matches("(?i)true|false")) {
                throw new IllegalArgumentException("Invalid color or visibility for type " + id);
            }
            var points = new ArrayList<Point>();
            for (Element marker : children(type, "Marker")) {
                int x = number(marker, "MarkerX"), y = number(marker, "MarkerY"), z = number(marker, "MarkerZ");
                if (x < 0 || x >= width || y < 0 || y >= height || z < 1) {
                    throw new IllegalArgumentException("Invalid coordinates for type " + id + " at (" + x + ", " + y + ", " + z + ").");
                }
                points.add(new Point(x, y, z));
            }
            total += points.size();
            sources.add(new Source(id, name, Color.decode(color), Boolean.parseBoolean(visible), List.copyOf(points)));
        }
        if (sources.isEmpty() || root.getElementsByTagName("Marker").getLength() != total) {
            throw new IllegalArgumentException("Missing marker types or misplaced markers.");
        }
        return new LegacyXml(filename, width, height, current, List.copyOf(sources));
    }

    int count() {
        return sources.stream().mapToInt(s -> s.points.size()).sum();
    }

    void validateTarget(int w, int h, int depth) {
        if (width != w || height != h) {
            throw new IllegalArgumentException("XML dimensions " + width + " x " + height
                    + " do not match this image (" + w + " x " + h + ").");
        }
        for (Source source : sources) {
            for (Point point : source.points) {
                if (point.z > depth) throw new IllegalArgumentException("Type " + source.id
                        + " uses slice " + point.z + " but this image has only " + depth + " Z slices.");
            }
        }
    }

    private static List<Element> children(Element parent, String tag) {
        var result = new ArrayList<Element>();
        for (var child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element element && tag.equals(element.getTagName())) result.add(element);
        }
        return result;
    }

    private static Element one(Element parent, String tag) {
        var list = children(parent, tag);
        if (list.size() != 1) throw new IllegalArgumentException("Expected one " + tag + " in " + parent.getTagName());
        return list.getFirst();
    }

    private static String text(Element parent, String tag) {
        String value = one(parent, tag).getTextContent().strip();
        if (value.contains("\r") || value.contains("\n")) throw new IllegalArgumentException("Invalid " + tag);
        return value;
    }

    private static int number(Element parent, String tag) {
        try {
            return Integer.parseInt(text(parent, tag));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Expected an integer for " + tag, ex);
        }
    }
}
