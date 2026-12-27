package com.nexvary.mc;

import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.InflaterInputStream;

/**
 * NEXVARY PDF Metadata Cleaner. Deliberately limited to single-revision,
 * generation-zero PDFs with classic xref and validated stream lengths. Never
 * searches for delimiters inside binary streams, never rasterizes the output.
 */
final class PdfProcessor {
    private static final int MAX_BYTES = 8 * 1024 * 1024, MAX_PAGES = 32;
    private static final Set<String> PROTECTED = names("Encrypt Sig ByteRange DocMDP Perms DocTimeStamp");
    private static final Set<String> COMPLEX = names(
        "Prev XRefStm XRef ObjStm Linearized AcroForm XFA JavaScript JS OpenAction AA " +
        "EmbeddedFiles EmbeddedFile Filespec AF EF Collection RichMedia Launch GoToR URI " +
        "PieceInfo OutputIntents EncryptMetadata Crypt SpiderInfo Requirements OCG OCProperties");
    private static final Set<String> PROPERTIES = names(
        "Author Title Subject Keywords Creator Producer CreationDate ModDate Trapped");
    private static final Pattern NUMBER = Pattern.compile("[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)");
    private static final Pattern UINT = Pattern.compile("[0-9]{1,10}");

    private static Set<String> names(String values) {
        return new HashSet<>(Arrays.asList(values.split(" ")));
    }

    private static final ThreadLocal<java.util.function.BooleanSupplier> STOP = new ThreadLocal<>();

    static void inspect(File src, MetadataCleaner.Report report) throws IOException {
        STOP.set(report.cancelled);
        try { inspectDocument(src,report); } finally { STOP.remove(); }
    }

    private static void inspectDocument(File src, MetadataCleaner.Report report) throws IOException {
        Document doc = new Document(src);
        doc.resources(false);
        report.images=doc.images;
        report.supported=doc.supported;
        report.tagged=doc.tagged;
        report.skipped=doc.skipped;
        report.pages = doc.pages;
        report.fields.addAll(doc.fields);
        report.retained.add("PDF content");
    }

    static void clean(File src, File dst, MetadataCleaner.Report report) throws IOException {
        STOP.set(report.cancelled);
        try { cleanDocument(src,dst,report); } finally { STOP.remove(); }
    }

    private static void cleanDocument(File src, File dst, MetadataCleaner.Report report) throws IOException {
        Document input = new Document(src);
        require(input.pages == report.pages);
        if (report.deep) input.resources(true);
        input.write(dst);
        if (report.issue != null) report.issue.phase = "VERIFY";
        Document output = new Document(dst);
        if (report.deep) {
            output.resources(false);
            require(output.tagged==0 && output.skipped==0 && output.images==input.images);
        }
        // The normalized graph (including fonts, text maps and ordered
        // page references) and every retained stream must be identical.
        require(output.fields.isEmpty() && output.pages == input.pages);
        require(input.root == output.root && input.live.equals(output.live));
        for (int id : input.live) {
            Node a = input.objects.get(id), b = output.objects.get(id);
            require(a.body().equals(b.body()) && a.length == b.length);
            for (int i = 0; i < a.length; ++i)
                require(input.data[a.offset + i] == output.data[b.offset + i]);
        }
        compareRendering(src, dst, input.pages);
    }

    private static PdfRenderer renderer(File file) throws IOException {
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        try { return new PdfRenderer(fd); }
        catch (Throwable e) { fd.close(); throw e; }
    }

    private static void compareRendering(File src, File dst, int pages) throws IOException {
        // Platform PDFium is independent of our lexer and serializer.
        try (PdfRenderer before = renderer(src); PdfRenderer after = renderer(dst)) {
            require(before.getPageCount() == pages && after.getPageCount() == pages);
            for (int i = 0; i < pages; ++i) {
                checkCancelled();
                try (PdfRenderer.Page a = before.openPage(i); PdfRenderer.Page b = after.openPage(i)) {
                    int w = a.getWidth(), h = a.getHeight();
                    require(w > 0 && h > 0 && w <= 14400 && h <= 14400);
                    require(w == b.getWidth() && h == b.getHeight());
                    double scale = Math.min(1, 768.0 / Math.max(w, h));
                    Bitmap left = render(a, scale);
                    try {
                        Bitmap right = render(b, scale);
                        try { require(left.sameAs(right)); }
                        finally { right.recycle(); }
                    } finally { left.recycle(); }
                }
            }
        }
    }

    private static Bitmap render(PdfRenderer.Page page, double scale) {
        Bitmap bmp = Bitmap.createBitmap(Math.max(1, (int)(page.getWidth() * scale)),
                Math.max(1, (int)(page.getHeight() * scale)), Bitmap.Config.ARGB_8888);
        try {
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bmp;
        } catch (Throwable e) { bmp.recycle(); throw e; }
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted() || (STOP.get()!=null && STOP.get().getAsBoolean())) throw new InterruptedIOException();
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new MetadataCleaner.Unsupported("PDF_COMPLEX");
    }

    private static int number(String token) throws IOException {
        require(UINT.matcher(token).matches());
        long n = Long.parseLong(token);
        require(n <= Integer.MAX_VALUE);
        return (int)n;
    }

    private static final class Node {
        final String token;
        Map<String, Node> dict;
        List<Node> array;
        int ref, offset, length = -1;

        Node(String token) { this.token = token; }

        Node get(String key) throws IOException {
            require(dict != null && dict.containsKey(key));
            return dict.get(key);
        }

        boolean is(String key, String value) {
            return dict != null && dict.containsKey(key) && dict.get(key).token.equals(value);
        }

        void collect(Queue<Integer> todo) {
            if (ref != 0) todo.add(ref);
            if (dict != null) for (Node n : dict.values()) n.collect(todo);
            if (array != null) for (Node n : array) n.collect(todo);
        }

        String body() {
            StringBuilder text = new StringBuilder();
            append(text);
            return text.toString();
        }

        void append(StringBuilder text) {
            text.append(token).append(' ');
            if (dict != null) {
                for (Map.Entry<String, Node> e : dict.entrySet()) {
                    text.append('/').append(e.getKey()).append(' ');
                    e.getValue().append(text);
                }
                text.append(">> ");
            } else if (array != null) {
                for (Node n : array) n.append(text);
                text.append("] ");
            } else if (ref != 0) text.append("0 R ");
        }
    }

    static final class Document {
        final byte[] data;
        final Map<Integer, Node> objects = new TreeMap<>();
        final Set<Integer> live = new TreeSet<>();
        final Set<String> fields = new LinkedHashSet<>();
        final Set<Integer> metadata = new HashSet<>();
        final String header;
        int pos, root, size, pages, tokens;
        int inflatedBudget = 24 * 1024 * 1024;

        Document(File src) throws IOException {
            if (src.length() > MAX_BYTES)
                throw new MetadataCleaner.Unsupported("PDF_LIMIT");
            if (src.length() > Runtime.getRuntime().maxMemory()/16)
                throw new MetadataCleaner.Unsupported("LIMIT");
            data = Files.readAllBytes(src.toPath());
            require(data.length >= 32);
            header = text(0, 8);
            try {
                parse();
            } catch (MetadataCleaner.Unsupported e) {
                // Incrementally signed documents can hit a prior EOF or form
                // before the parser reaches their signature. These indicators
                // refine the refusal only. They never authorize a rewrite or
                // establish signature validity.
                if (("PDF_COMPLEX".equals(e.getMessage()) || "PROTECTED".equals(e.getMessage()))
                        && protectionHint()) {
                    MetadataCleaner.Unsupported blocked=new MetadataCleaner.Unsupported("PROTECTED");
                    blocked.signatureHint=signatureHint;
                    throw blocked;
                }
                throw e;
            }
        }

        private boolean signatureHint;
        private boolean protectionHint() throws InterruptedIOException {
            boolean range = false, signature = false;
            for (pos = 0; pos < data.length; pos++) {
                if ((pos & 65535) == 0) checkCancelled();
                if (data[pos] != '/') continue;
                if (at("/Encrypt") && endsName(8)) return true;
                if (at("/ByteRange") && endsName(10)) range = true;
                if (at("/Sig") && endsName(4)) signature = true;
                if (signature && range) { signatureHint=true; return true; }
            }
            return false;
        }

        private boolean endsName(int length) {
            int i = pos + length;
            return i == data.length || white(data[i]) || "()<>[]{}/%".indexOf(data[i]) >= 0;
        }

        // Seek only through the terminal classic table. The full sequential pass
        // must independently match every xref offset, generation and object.
        private Map<Integer,Integer> index;
        private int indirectLength(int ref) throws IOException {
            int resume = pos;
            try {
                if (index == null) {
                    int start = Math.max(0, data.length - 1024);
                    int anchor = text(start, data.length).lastIndexOf("startxref");
                    require(anchor >= 0);
                    pos = start + anchor + 9;
                    pos = number(token());
                    require(pos < data.length && at("xref"));
                    expect("xref"); expect("0");
                    int count = number(token());
                    require(count > 1 && count <= 4096);
                    index = new HashMap<>();
                    for (int i = 0; i < count; i++) {
                        int offset = number(token()), generation = number(token());
                        if ("n".equals(token()) && generation == 0) index.put(i, offset);
                    }
                }
                require(index.containsKey(ref));
                pos = index.get(ref);
                require(pos < data.length);
                expect(Integer.toString(ref)); expect("0"); expect("obj");
                int length = number(token());
                expect("endobj");
                return length;
            } finally { pos = resume; }
        }

        private void parse() throws IOException {
            require(header.matches("%PDF-1[.][0-7]") && lineBreak(8));
            pos = 8;
            Map<Integer, Integer> offsets = new HashMap<>();
            while (true) {
                checkCancelled();
                skip();
                int start = pos;
                String next = token();
                if ("xref".equals(next)) {
                    trailer(start, offsets);
                    break;
                }
                int id = number(next);
                require(id > 0 && id < 4096 && offsets.put(id, start) == null);
                expect("0"); expect("obj");
                Node obj = value(0);
                objects.put(id, obj);
                skip();
                if (at("stream")) {
                    expect("stream");
                    require(lineBreak(pos));
                    if (data[pos++] == 13 && pos < data.length && data[pos] == 10) ++pos;
                    obj.offset = pos;
                    Node length = obj.get("Length");
                    obj.length = length.ref == 0 ? number(length.token) : indirectLength(length.ref);
                    require(obj.length <= data.length - pos);
                    require(!obj.dict.containsKey("F") && !obj.dict.containsKey("FFilter"));
                    pos += obj.length;
                    expect("endstream");
                }
                expect("endobj");
            }
            for (int id : metadata) checkMetadata(objects.get(id));
            Queue<Integer> queue = new ArrayDeque<>();
            queue.add(root);
            while (!queue.isEmpty()) {
                int id = queue.remove();
                if (!live.add(id)) continue;
                Node obj = objects.get(id);
                require(obj != null && !metadata.contains(id) && !obj.is("Type", "/Metadata")
                    && !obj.is("Subtype", "/XML"));
                checkRetained(obj);
                if (obj.length >= 0) checkStream(obj);
                obj.collect(queue);
            }
            Node catalog = objects.get(root);
            require(catalog.is("Type", "/Catalog"));
            pages = countPages(catalog.get("Pages").ref, 0, new HashSet<>(), 0);
            require(pages > 0 && pages <= MAX_PAGES);
            guardResources();
        }

        int countPages(int id, int parent, Set<Integer> seen, int depth) throws IOException {
            require(depth < 16 && seen.add(id) && live.contains(id));
            Node node = objects.get(id);
            if (parent != 0) require(node.get("Parent").ref == parent);
            if (node.is("Type", "/Page")) {
                if (node.dict.containsKey("Contents")) {
                    Node contents = node.get("Contents");
                    int contentId=contents.ref;
                    if (contents.ref > 0) contents = objects.get(contents.ref);
                    require(contents!=null);
                    if (contents.array != null) {
                        for (Node ref : contents.array) {
                            require(ref.ref > 0 && objects.get(ref.ref).length >= 0);
                            contentStreams.add(ref.ref);
                        }
                    } else {require(contents.length >= 0); contentStreams.add(contentId);}
                }
                return 1;
            }
            require(node.is("Type", "/Pages"));
            List<Node> children = node.get("Kids").array;
            require(children != null);
            int n = 0;
            for (Node child : children) {
                n += countPages(child.ref, id, seen, depth + 1);
                if (n > MAX_PAGES) throw new MetadataCleaner.Unsupported("PDF_LIMIT");
            }
            require(n == number(node.get("Count").token));
            return n;
        }

        private static boolean string(Node obj) {
            return obj.token.startsWith("(") ||
                    (obj.token.startsWith("<") && obj.dict == null);
        }

        // An indirect property could also be referenced by a page or resource.
        // This profile never guesses whether a shared object is disposable.
        private void checkRetained(Node n) throws IOException {
            if (n.dict != null) {
                for (Map.Entry<String, Node> entry : n.dict.entrySet()) {
                    String key = entry.getKey();
                    // A visible bookmark is document content, not the Info title.
                    if ("Title".equals(key) && singleBookmark(n)) continue;
                    require(!PROPERTIES.contains(key) && !"Info".equals(key));
                    if ("Type".equals(key) || "Subtype".equals(key))
                        require(entry.getValue().token.startsWith("/"));
                    checkRetained(entry.getValue());
                }
            }
            if (n.array != null) for (Node child : n.array) checkRetained(child);
        }

        private boolean singleBookmark(Node n) throws IOException {
            Node catalog = objects.get(root);
            if (catalog.dict == null || !catalog.dict.containsKey("Outlines")) return false;
            int id = catalog.get("Outlines").ref;
            Node outline = objects.get(id);
            if (outline == null || outline.dict == null || n.get("Parent").ref != id ||
                objects.get(outline.get("First").ref) != n || objects.get(outline.get("Last").ref) != n ||
                !string(n.get("Title")) || n.length >= 0 || !outline.is("Count", "1")) return false;
            List<Node> dest = n.get("Dest").array;
            if (dest == null || dest.size() != 5 || !"/XYZ".equals(dest.get(1).token)) return false;
            Node page = objects.get(dest.get(0).ref);
            return page != null && page.is("Type", "/Page");
        }

        // All referenced XObjects (including nested Forms) are already in live.
        // Work on distinct object IDs. Only rewrite direct, bounded DCT streams.
        int images, supported, tagged, skipped;
        private boolean inlineOrUnknown;
        private final Set<Integer> contentStreams = new HashSet<>();

        void resources(boolean rewrite) throws IOException {
            images = supported = tagged = skipped = 0;
            for (int id : live) {
                checkCancelled();
                Node n = objects.get(id);
                if (n.is("Subtype", "/Image")) {
                    images++;
                    if (images > 256 || !n.is("Filter", "/DCTDecode") ||
                        n.length < 4 || n.length > 4194304 || n.get("Length").ref != 0 ||
                        !n.is("BitsPerComponent","8") || n.dict.containsKey("SMask") ||
                        n.dict.containsKey("Mask") || n.dict.containsKey("ImageMask") ||
                        n.dict.containsKey("DecodeParms") || n.dict.containsKey("Alternates")) {
                        skipped++;
                        continue;
                    }
                    Set<String> tags;
                    try {
                        tags = Jpeg.scan(new ByteArrayInputStream(data,n.offset,n.length), null);
                    } catch (InterruptedIOException e) { throw e; }
                    catch (IOException e) { skipped++; continue; }
                    if (tags.contains("ICC") || tags.contains("APP14") || tags.contains("APP2")) {
                        skipped++;
                        continue;
                    }
                    supported++;
                    if (tags.isEmpty()) continue;
                    tagged++;
                    if (rewrite) {
                        // Compact the in-memory staging bytes only. The source file is read-only.
                        ByteArrayOutputStream clean = new ByteArrayOutputStream(n.length);
                        Jpeg.scan(new ByteArrayInputStream(data,n.offset,n.length), clean);
                        byte[] bytes = clean.toByteArray();
                        require(bytes.length <= n.length);
                        require(Jpeg.scan(new ByteArrayInputStream(bytes),null).isEmpty());
                        System.arraycopy(bytes,0,data,n.offset,bytes.length);
                        n.length = bytes.length;
                        n.dict.put("Length",new Node(Integer.toString(n.length)));
                    }
                }
            }
            if (inlineOrUnknown) skipped++;
            if (rewrite && skipped != 0) throw new MetadataCleaner.Unsupported("RESOURCE");
        }

        // Conservative content check. An ambiguous inline image blocks deep export.
        // Page content is never modified. Form streams and patterns use the same guard.
        private void guardResources() throws IOException {
            for (int id : live) {
                Node n = objects.get(id);
                if (n.is("Subtype","/Type3")) inlineOrUnknown = true;
                if (n.is("Subtype","/Form") || n.dict != null && n.dict.containsKey("PatternType"))
                    contentStreams.add(id);
                guardProfile(n);
            }
            for (int id : contentStreams) {
                Node n = objects.get(id);
                if (n.length < 0) { inlineOrUnknown = true; continue; }
                if (n.dict.containsKey("DecodeParms")) { inlineOrUnknown = true; continue; }
                try (InputStream in = decodedStream(n)) {
                    byte[] buffer = new byte[8192];
                    boolean b = false;
                    for (int count; (count=in.read(buffer))!=-1;) {
                        checkCancelled();
                        for (int i=0;i<count;i++) {
                            if (b && buffer[i]=='I') { inlineOrUnknown=true; break; }
                            b=buffer[i]=='B';
                        }
                        if (inlineOrUnknown) break;
                    }
                }
            }
        }
        private void guardProfile(Node n) throws IOException {
            if (n.array != null) {
                if (!n.array.isEmpty() && "/ICCBased".equals(n.array.get(0).token)) checkProfile(n);
                for (Node child:n.array) guardProfile(child);
            }
            if (n.dict != null) for (Node child:n.dict.values()) guardProfile(child);
        }
        private final Set<Integer> profiles = new HashSet<>();
        private void checkProfile(Node n) throws IOException {
            if (n.array.size()!=2) {inlineOrUnknown=true;return;}
            int id=n.array.get(1).ref;
            if (!profiles.add(id)) return;
            Node profile = objects.get(id);
            if (profile==null || profile.length<0 || profile.dict.containsKey("DecodeParms")) {
                inlineOrUnknown=true;
                return;
            }
            // Preserve the known MuPDF sRGB profile verbatim. Unknown profiles require review.
            try (InputStream in=decodedStream(profile)) {
                java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
                byte[] buf=new byte[4096];
                for (int k;(k=in.read(buf))!=-1;) {checkCancelled();hash.update(buf,0,k);}
                String fingerprint=new java.math.BigInteger(1,hash.digest()).toString(16);
                if (!"eddaf344b5edea13269e0d20055f335610e5e0b6e33e6e536f2701bc18c5f7d5".equals(fingerprint))
                    inlineOrUnknown=true;
            } catch (java.security.NoSuchAlgorithmException e) {throw new IOException(e);}
        }
        private InputStream decodedStream(Node n) throws IOException {
            InputStream raw = new ByteArrayInputStream(data,n.offset,n.length);
            if (!n.dict.containsKey("Filter")) return raw;
            Node f=n.get("Filter");
            if (f.array!=null) {
                if (f.array.size()==2) raw=ascii85(raw);
                f=f.array.get(f.array.size()-1);
            }
            if (!"/FlateDecode".equals(f.token)) {
                inlineOrUnknown=true;
                return new ByteArrayInputStream(new byte[0]);
            }
            return new InflaterInputStream(raw);
        }

        private void checkStream(Node obj) throws IOException {
            if (obj.is("Subtype", "/Image")) {
                int w = number(obj.get("Width").token), h = number(obj.get("Height").token);
                require(w > 0 && h > 0 && (long)w * h <= 16000000L);
            }
            if (!obj.dict.containsKey("Filter")) return;
            Node filter = obj.get("Filter");
            InputStream source = new ByteArrayInputStream(data, obj.offset, obj.length);
            if (filter.array != null) {
                List<Node> filters = filter.array;
                require(filters.size() == 1 || (filters.size() == 2 &&
                        "/ASCII85Decode".equals(filters.get(0).token)));
                if (filters.size() == 2) source = ascii85(source);
                filter = filters.get(filters.size() - 1);
            }
            if ("/DCTDecode".equals(filter.token)) {
                require(obj.is("Subtype", "/Image"));
                return;
            }
            require("/FlateDecode".equals(filter.token));
            try (InputStream in = new InflaterInputStream(source)) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) != -1;) {
                    checkCancelled();
                    inflatedBudget -= n;
                    require(inflatedBudget >= 0);
                }
            }
        }

        // ReportLab commonly wraps zlib data in ASCII85. Decode only for
        // enforcing the inflation limit; never replace the actual page data.
        private InputStream ascii85(InputStream in) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            long value = 0;
            int count = 0;
            for (;;) {
                int c = in.read();
                require(c != -1);
                if (white((byte)c)) continue;
                boolean last = c == '~';
                if (last) {
                    require(in.read() == '>' && count != 1);
                    while ((c = in.read()) != -1) require(white((byte)c));
                    if (count == 0) break;
                    for (int i = count; i < 5; ++i) value = value * 85 + 84;
                } else if (c == 'z') {
                    require(count == 0);
                    count = 5;
                } else {
                    require(c >= '!' && c <= 'u');
                    value = value * 85 + c - '!';
                    if (++count < 5) continue;
                }
                require(value <= 0xffffffffL && out.size() <= 4 * 1024 * 1024);
                for (int i = 0; i < count - 1; ++i) out.write((int)(value >>> (24 - 8 * i)));
                if (last) break;
                count = 0;
                value = 0;
            }
            return new ByteArrayInputStream(out.toByteArray());
        }

        void checkMetadata(Node obj) throws IOException {
            require(obj != null && obj.is("Type", "/Metadata") && obj.is("Subtype", "/XML")
                    && obj.length > 0 && !obj.dict.containsKey("DecodeParms"));
            InputStream raw = new ByteArrayInputStream(data, obj.offset, obj.length);
            if (obj.dict.containsKey("Filter")) {
                require(obj.is("Filter", "/FlateDecode"));
                raw = new InflaterInputStream(raw);
            }
            try (InputStream in = raw) {
                ByteArrayOutputStream xml = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) != -1;) {
                    require(xml.size() + n <= 512 * 1024);
                    xml.write(buf, 0, n);
                }
                String value = new String(xml.toByteArray(), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                require(value.contains("<") && value.indexOf(0) < 0 && !value.contains("pdfaid")
                        && !value.contains("pdfa/ns/id") && !value.contains("pdfxid"));
            }
        }

        void trailer(int start, Map<Integer, Integer> offsets) throws IOException {
            expect("0");
            size = number(token());
            require(size > 1 && size <= 4096);
            for (int id = 0; id < size; ++id) {
                int x = number(token()), gen = number(token());
                String flag = token();
                if ("n".equals(flag)) {
                    require(gen == 0 && Integer.valueOf(x).equals(offsets.remove(id)));
                } else require("f".equals(flag) && !offsets.containsKey(id));
            }
            require(offsets.isEmpty());
            expect("trailer");
            Node trailer = value(0);
            require(number(trailer.get("Size").token) == size);
            root = trailer.get("Root").ref;
            require(root > 0);
            for (String key : trailer.dict.keySet()) {
                if ("ID".equals(key)) {
                    List<Node> ids = trailer.get(key).array;
                    require(ids != null && ids.size() == 2 && string(ids.get(0)) && string(ids.get(1)));
                    fields.add("PDF ID");
                }
                else if ("Info".equals(key)) {
                    int info = trailer.get(key).ref;
                    Node props = objects.get(info);
                    require(props != null && props.dict != null && props.length < 0);
                    fields.add("PDF Info");
                    for (String name : props.dict.keySet()) {
                        Node prop = props.get(name);
                        require(string(prop) || prop.token.startsWith("/") ||
                                "null".equals(prop.token) || (prop.ref == 0 && NUMBER.matcher(prop.token).matches()));
                        fields.add(PROPERTIES.contains(name) ? name : "Custom PDF");
                    }
                    // An Info object must never double as part of the content.
                    objects.remove(info);
                } else if ("DocChecksum".equals(key)) {
                    // Discard only the exact trailer checksum shape emitted by Writer.
                    require(trailer.get(key).token.matches("/[A-Fa-f0-9]{32}"));
                    fields.add("Custom PDF");
                } else require("Root".equals(key) || "Size".equals(key));
            }
            expect("startxref");
            require(number(token()) == start);
            while (pos < data.length && white(data[pos])) ++pos;
            require(at("%%EOF"));
            pos += 5;
            while (pos < data.length && white(data[pos])) ++pos;
            require(pos == data.length);
        }

        Node value(int depth) throws IOException {
            require(depth <= 24);
            String s = token();
            Node n = new Node(s);
            if ("<<".equals(s)) {
                n.dict = new LinkedHashMap<>();
                while (true) {
                    String key = token();
                    if (">>".equals(key)) break;
                    require(key.startsWith("/"));
                    key = key.substring(1);
                    Node child = value(depth + 1);
                    if ("Annots".equals(key)) require(child.array != null && child.array.isEmpty());
                    require(n.dict.put(key, child) == null);
                }
                Node xmp = n.dict.remove("Metadata");
                if (xmp != null) {
                    require(xmp.ref > 0);
                    metadata.add(xmp.ref);
                    fields.add("XMP");
                }
            } else if ("[".equals(s)) {
                n.array = new ArrayList<>();
                skip();
                while (!at("]")) {
                    n.array.add(value(depth + 1));
                    skip();
                }
                ++pos;
            } else if (UINT.matcher(s).matches()) {
                int saved = pos;
                if ("0".equals(token()) && "R".equals(token())) {
                    n.ref = number(s);
                    require(n.ref > 0);
                } else pos = saved;
            } else {
                require(s.startsWith("/") || s.startsWith("(") || (s.startsWith("<") && s.endsWith(">"))
                    || s.equals("true") || s.equals("false") || s.equals("null") || NUMBER.matcher(s).matches());
            }
            return n;
        }

        void expect(String s) throws IOException { require(s.equals(token())); }
        String text(int start, int end) {
            return new String(data, start, end - start, StandardCharsets.ISO_8859_1);
        }
        boolean at(String s) {
            if (pos > data.length - s.length()) return false;
            for (int i = 0; i < s.length(); ++i) if (data[pos+i] != s.charAt(i)) return false;
            return true;
        }
        boolean lineBreak(int at) { return at < data.length && (data[at] == 10 || data[at] == 13); }
        static boolean white(byte b) { return b == 0 || b == 9 || b == 10 || b == 12 || b == 13 || b == 32; }
        void skip() {
            while (pos < data.length) {
                if (white(data[pos])) ++pos;
                else if (data[pos] == '%') while (pos < data.length && !lineBreak(pos)) ++pos;
                else break;
            }
        }

        String token() throws IOException {
            skip();
            require(pos < data.length && ++tokens <= 80000);
            int start = pos;
            byte first = data[pos++];
            if (first == '(') {
                int level = 1;
                while (level > 0) {
                    require(pos < data.length);
                    byte b = data[pos++];
                    if (b == 92) ++pos;
                    else if (b == '(') ++level;
                    else if (b == ')') --level;
                }
            } else if ((first == '<' && at("<")) || (first == '>' && at(">"))) ++pos;
            else if (first == '<') {
                while (pos < data.length && data[pos] != '>') {
                    require(white(data[pos]) || Character.digit(data[pos],16) >= 0);
                    ++pos;
                }
                require(pos < data.length);
                ++pos;
            } else if (first != '[' && first != ']' && first != '>' && first != ')') {
                while (pos < data.length && !white(data[pos]) && "()<>[]{}/%".indexOf(data[pos]) < 0)
                    ++pos;
                require(pos - start <= 128);
            }
            require(pos - start <= 65536);
            String t = text(start, pos);
            if (first == '/') {
                require(t.length() > 1 && t.replace("#20"," ").indexOf('#') < 0);
                String name = t.substring(1);
                if ("OutputIntents".equals(name)) throw new MetadataCleaner.Unsupported("ARCHIVE");
                if (PROTECTED.contains(name)) throw new MetadataCleaner.Unsupported("PROTECTED");
                require(!COMPLEX.contains(name));
            }
            return t;
        }

        void write(File file) throws IOException {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
                out.writeBytes(header + "\n%\u00e2\u00e3\u00cf\u00d3\n");
                int[] offsets = new int[size];
                for (int id : live) {
                    checkCancelled();
                    Node obj = objects.get(id);
                    offsets[id] = out.size();
                    out.writeBytes(id + " 0 obj\n" + obj.body());
                    if (obj.length >= 0) {
                        out.writeBytes("\nstream\n");
                        out.write(data, obj.offset, obj.length);
                        out.writeBytes("\nendstream");
                    }
                    out.writeBytes("\nendobj\n");
                }
                int xref = out.size();
                out.writeBytes("xref\n0 " + size + "\n");
                int next = 0;
                for (int id = size - 1; id >= 0; --id) {
                    if (offsets[id] == 0) { offsets[id] = next; next = id; }
                }
                for (int id = 0; id < size; ++id) {
                    String flag = id == 0 ? "65535 f" : live.contains(id) ? "00000 n" : "00001 f";
                    out.writeBytes(String.format(Locale.ROOT, "%010d %s \n", offsets[id], flag));
                }
                out.writeBytes("trailer\n<< /Size " + size + " /Root " + root +
                    " 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
            }
        }
    }
}
