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
 * NEXVARY PDF Metadata Cleaner. Normalizes classic and indexed generation-zero
 * objects to one revision, checking lengths before accessing stream data. Never
 * searches for delimiters inside binary streams, never rasterizes the output.
 */
final class PdfProcessor {
    private static final Set<String> PROTECTED = names("Encrypt Sig ByteRange DocMDP Perms DocTimeStamp");
    private static final Set<String> COMPLEX = names(
        "XFA JavaScript JS OpenAction AA " +
        "EmbeddedFiles EmbeddedFile Filespec AF EF Collection RichMedia Launch GoToR URI " +
        "Extensions DPartRoot DSS NeedsRendering PieceInfo OutputIntents EncryptMetadata Crypt SpiderInfo Requirements OCG OCProperties");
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
        if(!doc.widgets.isEmpty()) report.retained.add("AcroForm");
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
        PdfOutputAudit.verify(output.data,report.cancelled);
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
        compareRendering(src, dst, input.pages, report);
    }

    private static PdfRenderer renderer(File file) throws IOException {
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        try { return new PdfRenderer(fd); }
        catch (Throwable e) { fd.close(); throw e; }
    }

    private static void compareRendering(File src, File dst, int pages, MetadataCleaner.Report report) throws IOException {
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
                        try {
                            require(left.sameAs(right));
                            if(i==0 && report.stage) {
                                double preview=Math.min(1,report.previewEdge/(double)Math.max(w,h));
                                report.thumbnail=render(a,preview);
                                report.afterThumbnail=render(b,preview);
                            }
                        }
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
        byte[] data;
        final Map<Integer, Node> objects = new TreeMap<>();
        final Set<Integer> live = new TreeSet<>();
        final Set<String> fields = new LinkedHashSet<>();
        final Set<Integer> metadata = new HashSet<>();
        final Set<Integer> previews = new HashSet<>();
        final String header;
        int pos, root, size, pages, tokens;
        final long heap=Runtime.getRuntime().maxMemory();
        final int objectLimit=(int)Math.min(65536,heap/16384);
        final int pageLimit=(int)Math.min(4096,heap/131072);
        int inflatedBudget=(int)Math.min(512L<<20,heap/2);

        Document(File src) throws IOException {
            if (src.length()>Math.min(heap/12,Integer.MAX_VALUE-8L))
                throw new MetadataCleaner.Unsupported("PDF_LIMIT",Math.min(heap/12,Integer.MAX_VALUE-8L),"B");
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
                    blocked.signatureHint=signatureHint || e.signatureHint;
                    throw blocked;
                }
                throw e;
            }
        }

        private boolean signatureHint;
        private boolean protectionHint() throws InterruptedIOException {
            for (pos = 0; pos < data.length; pos++) {
                if ((pos & 65535) == 0) checkCancelled();
                if (data[pos] != '/') continue;
                if (at("/Encrypt") && endsName(8)) return true;
                if ((at("/ByteRange") && endsName(10)) || (at("/Sig") && endsName(4))) {
                    signatureHint=true;
                    return true;
                }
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
                    require(count > 1 && count <= objectLimit);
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

        // Read the last revision first. A free entry shadows every older version.
        // Only generation-zero live references are emitted by the writer.
        private static final class Entry {
            final int kind, location, slot;
            Entry(int k,int x,int y){kind=k;location=x;slot=y;}
        }
        private final Map<Integer,Entry> current=new TreeMap<>();
        private final Set<Integer> visited=new HashSet<>();
        private boolean indexed;

        private int scalar(Node n) throws IOException {
            require(n.ref==0);
            return number(n.token);
        }

        private Node indirect(int id,int at) throws IOException {
            require(at>0 && at<data.length);
            pos=at;
            int actual=number(token());
            require(actual>0 && actual<objectLimit && (id==0 || id==actual));
            expect("0"); expect("obj");
            Node n=value(0);
            skip();
            if(at("stream")){
                expect("stream");
                require(lineBreak(pos));
                if(data[pos++]==13 && pos<data.length && data[pos]==10) pos++;
                n.offset=pos;
                Node length=n.get("Length");
                if(length.ref!=0){
                    Entry e=current.get(length.ref);
                    require(e!=null && e.kind==1 && e.slot==0 && e.location>0 && e.location<data.length);
                    pos=e.location;
                    expect(Integer.toString(length.ref)); expect("0"); expect("obj");
                    n.length=number(token()); expect("endobj");
                    pos=n.offset;
                } else n.length=scalar(length);
                require(n.length<=data.length-pos && !n.dict.containsKey("F") && !n.dict.containsKey("FFilter"));
                pos+=n.length;
                expect("endstream");
            }
            expect("endobj");
            return n;
        }

        private byte[] unpack(Node n,int limit) throws IOException {
            require(n.length>0);
            InputStream source=new ByteArrayInputStream(data,n.offset,n.length);
            if(n.dict.containsKey("Filter")){
                require(n.is("Filter","/FlateDecode"));
                source=new InflaterInputStream(source);
            }
            try(InputStream in=source){
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] block=new byte[8192];
                for(int k;(k=in.read(block))!=-1;){
                    checkCancelled();
                    inflatedBudget-=k;
                    require(inflatedBudget>=0 && k<=limit-out.size());
                    out.write(block,0,k);
                }
                return out.toByteArray();
            }
        }

        private Node xrefStream(int at,Map<Integer,Entry> entries) throws IOException {
            Node n=indirect(0,at);
            require(n.is("Type","/XRef"));
            int count=scalar(n.get("Size"));
            require(count>1 && count<=objectLimit);
            List<Node> widths=n.get("W").array;
            require(widths!=null && widths.size()==3);
            int[] w=new int[3];
            int stride=0;
            for(int i=0;i<3;i++){
                w[i]=scalar(widths.get(i));
                require(w[i]<=8);
                stride+=w[i];
            }
            require(stride>0);
            boolean predict=false;
            if(n.dict.containsKey("DecodeParms")){
                Node params=n.get("DecodeParms");
                int predictor=scalar(params.get("Predictor"));
                require(predictor==1 || (predictor>=10 && predictor<=15 &&
                        scalar(params.get("Columns"))==stride));
                predict=predictor!=1;
            }
            byte[] raw=unpack(n,count*(stride+1));
            List<Node> ranges=n.dict.containsKey("Index")?n.get("Index").array:
                    Arrays.asList(new Node("0"),n.get("Size"));
            require(ranges!=null && ranges.size()%2==0);
            int p=0;
            byte[] row=new byte[stride];
            int[] fields=new int[3];
            for(int r=0;r<ranges.size();r+=2){
                int first=scalar(ranges.get(r)), total=scalar(ranges.get(r+1));
                require(total<=count-first);
                for(int id=first;id<first+total;id++){
                    require(raw.length-p>=stride+(predict?1:0));
                    int filter=predict?raw[p++]:0;
                    require(filter>=0 && filter<=4);
                    int diagonal=0;
                    for(int i=0;i<stride;i++){
                        int top=row[i]&255, left=i==0?0:row[i-1]&255;
                        int a=Math.abs(top-diagonal),b=Math.abs(left-diagonal),c=Math.abs(left+top-2*diagonal);
                        int delta=switch(filter){
                            case 1 -> left;
                            case 2 -> top;
                            case 3 -> (left+top)/2;
                            case 4 -> a<=b && a<=c?left:b<=c?top:diagonal;
                            default -> 0;
                        };
                        row[i]=(byte)(raw[p++]+delta);
                        diagonal=top;
                    }
                    int offset=0;
                    for(int j=0;j<3;j++){
                        long x=j==0 && w[j]==0?1:0;
                        for(int i=0;i<w[j];i++){
                            x=x*256+(row[offset++]&255);
                            require(x<=Integer.MAX_VALUE);
                        }
                        fields[j]=(int)x;
                    }
                    require(fields[0]<=2 && entries.put(id,new Entry(fields[0],fields[1],fields[2]))==null);
                }
            }
            require(p==raw.length);
            return n;
        }

        private Node revision(int offset) throws IOException {
            require(offset>0 && offset<data.length && visited.add(offset) && visited.size()<=128);
            pos=offset;
            Map<Integer,Entry> entries=new HashMap<>();
            Node trailer;
            if(at("xref")){
                expect("xref");
                while(true){
                    String next=token();
                    if("trailer".equals(next)) break;
                    int first=number(next), count=number(token());
                    require(count>0 && count<=objectLimit-first);
                    for(int id=first;id<first+count;id++){
                        int x=number(token()),gen=number(token());
                        String flag=token();
                        require("n".equals(flag) || "f".equals(flag));
                        require(entries.put(id,new Entry("n".equals(flag)?1:0,x,gen))==null);
                    }
                }
                trailer=value(0);
                require(trailer.dict!=null);
                if(trailer.dict.containsKey("XRefStm")){
                    int saved=pos;
                    Map<Integer,Entry> supplement=new HashMap<>();
                    xrefStream(scalar(trailer.get("XRefStm")),supplement);
                    entries.putAll(supplement);
                    pos=saved;
                }
            } else trailer=xrefStream(offset,entries);
            int count=scalar(trailer.get("Size"));
            require(count>1 && count<=objectLimit);
            for(Map.Entry<Integer,Entry> pair:entries.entrySet()){
                require(pair.getKey()<count);
                current.putIfAbsent(pair.getKey(),pair.getValue());
            }
            return trailer;
        }

        private void compressed(int container,Node stream) throws IOException {
            require(stream.is("Type","/ObjStm") && !stream.dict.containsKey("DecodeParms"));
            int count=scalar(stream.get("N")), first=scalar(stream.get("First"));
            require(count>0 && count<=objectLimit);
            byte[] expanded=unpack(stream,Math.min(8388608,inflatedBudget));
            require(first<expanded.length);
            byte[] original=data;
            int saved=pos;
            try{
                data=expanded;
                pos=0;
                int[] ids=new int[count], starts=new int[count+1];
                for(int i=0;i<count;i++){
                    ids[i]=number(token());
                    int relative=number(token());
                    require(relative<data.length-first && (i==0?relative==0:relative+first>starts[i-1]));
                    starts[i]=first+relative;
                }
                require(pos<=first);
                starts[count]=data.length;
                for(int i=0;i<count;i++){
                    checkCancelled();
                    Entry e=current.get(ids[i]);
                    if(e==null || e.kind!=2 || e.location!=container || e.slot!=i) continue;
                    pos=starts[i];
                    Node child=value(0);
                    skip();
                    require(pos==starts[i+1] && objects.put(ids[i],child)==null);
                }
            }finally{data=original;pos=saved;}
        }

        private void readIndex(int start) throws IOException {
            indexed=true;
            Node latest=revision(start);
            expect("startxref");
            int pointer=number(token());
            boolean linear=pointer==0 && latest.dict.containsKey("Prev") && scalar(latest.get("Prev"))>start;
            if(linear){
                // In a linearized PDF the first trailer points forward to the main table.
                // The final startxref points back to this first section.
                pos=8;
                skip();
                Node hints=indirect(0,pos);
                require(hints.dict!=null && hints.is("Linearized","1") && scalar(hints.get("L"))==data.length);
            } else {
                require(pointer==start);
                endOfFile();
            }
            size=scalar(latest.get("Size"));
            Node cursor=latest;
            while(cursor.dict.containsKey("Prev")){
                if(!linear) fields.add("PDF revisions");
                int prev=scalar(cursor.get("Prev"));
                cursor=revision(prev);
                if(linear){
                    require(!cursor.dict.containsKey("Prev"));
                    expect("startxref");
                    require(number(token())==start);
                    endOfFile();
                }
                if(!latest.dict.containsKey("Root")) latest.dict.put("Root",cursor.get("Root"));
                if(!latest.dict.containsKey("Info") && cursor.dict.containsKey("Info"))
                    latest.dict.put("Info",cursor.get("Info"));
            }
            Set<Integer> containers=new HashSet<>();
            for(Map.Entry<Integer,Entry> pair:current.entrySet()){
                checkCancelled();
                Entry e=pair.getValue();
                int id=pair.getKey();
                if(e.kind==0) continue;
                require(id>0 && id<size);
                if(e.kind==2) containers.add(e.location);
                else{
                    require(e.slot==0);
                    objects.put(id,indirect(id,e.location));
                }
            }
            for(int id:containers){
                require(objects.containsKey(id));
                compressed(id,objects.get(id));
            }
            for(Map.Entry<Integer,Entry> pair:current.entrySet())
                if(pair.getValue().kind==2) require(objects.containsKey(pair.getKey()));
            for(String key:names("Type W Index Length Filter DecodeParms Prev XRefStm"))
                latest.dict.remove(key);
            properties(latest);
        }

        private void parse() throws IOException {
            require((header.matches("%PDF-1[.][0-7]") || header.equals("%PDF-2.0")) && lineBreak(8));
            String tail=text(Math.max(0,data.length-4096),data.length);
            int marker=tail.lastIndexOf("startxref");
            require(marker>=0);
            pos=data.length-tail.length()+marker+9;
            int startxref=number(token());
            require(startxref>0 && startxref<data.length);
            pos=startxref;
            if(!at("xref") || text(0,Math.min(1024,data.length)).contains("/Linearized") || tail.substring(0,marker).contains("/Prev") ||
                    tail.substring(0,marker).contains("/XRefStm")) readIndex(startxref);
            else classic();
            validate();
        }

        private void classic() throws IOException {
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
                require(id > 0 && id < objectLimit && offsets.put(id, start) == null);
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
        }

        private void validate() throws IOException {
            for (int id : metadata) checkMetadata(objects.get(id));
            Queue<Integer> queue = new ArrayDeque<>();
            require(objects.get(root) != null);
            readBookmarks(objects.get(root));
            readForm(objects.get(root));
            queue.add(root);
            while (!queue.isEmpty()) {
                int id = queue.remove();
                if (!live.add(id)) continue;
                Node obj = objects.get(id);
                require(obj != null && !metadata.contains(id) && !obj.is("Type", "/XRef") && !obj.is("Type", "/ObjStm") && !obj.is("Type", "/Metadata")
                    && !obj.is("Subtype", "/XML"));
                checkRetained(obj);
                if (obj.length >= 0) checkStream(obj);
                obj.collect(queue);
            }
            Node catalog = objects.get(root);
            require(catalog.is("Type", "/Catalog"));
            if (catalog.dict.containsKey("Version")) require(catalog.is("Version","/"+header.substring(5)));
            pages = countPages(catalog.get("Pages").ref, 0, new HashSet<>(), 0);
            require(pages > 0 && pages <= pageLimit);
            require(pageIds.containsAll(destinations) && linkedWidgets.equals(widgets));
            // Never remove a preview which also supplies visible page content.
            require(Collections.disjoint(live, previews));
            require(Collections.disjoint(live, propertyIds));
            guardResources();
        }

        int countPages(int id, int parent, Set<Integer> seen, int depth) throws IOException {
            require(depth < 16 && seen.add(id) && live.contains(id));
            Node node = objects.get(id);
            if (parent != 0) require(node.get("Parent").ref == parent);
            if (node.is("Type", "/Page")) {
                pageIds.add(id);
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
                if (n > pageLimit) throw new MetadataCleaner.Unsupported("PAGE_LIMIT",pageLimit,"pages");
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
                Node thumb = n.dict.remove("Thumb");
                if (thumb != null) {
                    require(n.is("Type","/Page") && thumb.ref > 0);
                    Node image=objects.get(thumb.ref);
                    require(image!=null && image.length>0 && image.is("Subtype","/Image"));
                    previews.add(thumb.ref);
                    fields.add("Thumbnail");
                }
                for (Map.Entry<String, Node> entry : n.dict.entrySet()) {
                    String key = entry.getKey();
                    if ("AcroForm".equals(key)) require(n==objects.get(root));
                    if ("Annots".equals(key)) checkLinks(n,entry.getValue());
                    if ("Prev".equals(key)) require(bookmarks.contains(n));
                    // A visible bookmark is document content, not the Info title.
                    if ("Title".equals(key) && bookmarks.contains(n)) continue;
                    require(!PROPERTIES.contains(key) && !"Info".equals(key));
                    if ("Type".equals(key) || "Subtype".equals(key))
                        require(entry.getValue().token.startsWith("/"));
                    checkRetained(entry.getValue());
                }
            }
            if (n.array != null) for (Node child : n.array) checkRetained(child);
        }

        private static final Set<String> FORM_KEYS=names("Fields DA DR NeedAppearances");
        private static final Set<String> TEXT_KEYS=names("Type Subtype FT Rect P F Ff T V DV DA AP Q MaxLen");
        final Set<Integer> widgets=new HashSet<>(), linkedWidgets=new HashSet<>();

        // A form value is document content. Accept only terminal text widgets with
        // a fixed appearance, one page association and no scripts or actions.
        private void readForm(Node catalog) throws IOException {
            if(catalog.dict==null || !catalog.dict.containsKey("AcroForm")) return;
            Node form=catalog.get("AcroForm");
            if(form.ref!=0) form=objects.get(form.ref);
            require(form!=null && form.length<0 && form.dict!=null && FORM_KEYS.containsAll(form.dict.keySet()));
            require(!form.dict.containsKey("NeedAppearances") || form.is("NeedAppearances","false"));
            require(string(form.get("DA")) && form.get("DR").dict!=null);
            List<Node> ids=form.get("Fields").array;
            require(ids!=null && !ids.isEmpty() && ids.size()<=512);
            Set<String> seen=new HashSet<>();
            for(Node f:ids){
                checkCancelled();
                require(f.ref>0 && widgets.add(f.ref));
                Node field=objects.get(f.ref);
                require(field!=null && field.length<0 && field.is("Subtype","/Widget") && field.is("FT","/Tx")
                        && TEXT_KEYS.containsAll(field.dict.keySet()));
                require(field.get("P").ref>0 && string(field.get("T")) && seen.add(field.get("T").token));
                for(String key:Arrays.asList("V","DV","DA"))
                    if(field.dict.containsKey(key)) require(string(field.get(key)));
                if(field.dict.containsKey("F")) require((scalar(field.get("F"))&~4)==0);
                if(field.dict.containsKey("Ff")) require((scalar(field.get("Ff"))&~3)==0);
                if(field.dict.containsKey("Q")) require(scalar(field.get("Q"))<=2);
                if(field.dict.containsKey("MaxLen")) require(scalar(field.get("MaxLen"))>0);
                checkAppearance(field);
            }
        }

        private final Set<Integer> destinations = new HashSet<>();
        private final Set<Integer> pageIds = new HashSet<>();
        private final Set<Integer> linkIds = new HashSet<>();
        private static final Set<String> LINK_KEYS = names("Type Subtype Rect Border P Dest A H");
        private static final Set<String> GOTO_KEYS = names("Type S D");

        private static boolean directNumber(Node n) {
            return n.ref == 0 && NUMBER.matcher(n.token).matches();
        }

        private static void numbers(Node n, int count) throws IOException {
            require(n.array != null && n.array.size() == count);
            for (Node item : n.array) require(directNumber(item));
        }

        private void checkDestination(Node destination) throws IOException {
            List<Node> a = destination.array;
            require(a != null && a.size() >= 2 && a.get(0).ref > 0);
            destinations.add(a.get(0).ref);
            String kind = a.get(1).token;
            if ("/Fit".equals(kind) || "/FitB".equals(kind)) {
                require(a.size() == 2);
                return;
            }
            if ("/XYZ".equals(kind)) require(a.size() == 5);
            else if ("/FitR".equals(kind)) require(a.size() == 6);
            else {
                require("/FitH".equals(kind) || "/FitV".equals(kind) ||
                        "/FitBH".equals(kind) || "/FitBV".equals(kind));
                require(a.size() == 3);
            }
            for (int i=2; i<a.size(); i++)
                require(directNumber(a.get(i)) || (!"/FitR".equals(kind) && "null".equals(a.get(i).token)));
        }

        private static final Set<String> MARKUP_KEYS = names("Type Subtype Rect P QuadPoints C CA F AP");
        private static final Set<String> MARKUP_TYPES = names("/Highlight /Underline /StrikeOut /Squiggly");

        private void localDestination(Node item) throws IOException {
            require(item.dict.containsKey("Dest") != item.dict.containsKey("A"));
            if(item.dict.containsKey("Dest")) checkDestination(item.get("Dest"));
            else {
                Node action=item.get("A");
                require(action.is("S","/GoTo") && GOTO_KEYS.containsAll(action.dict.keySet()));
                if(action.dict.containsKey("Type")) require(action.is("Type","/Action"));
                checkDestination(action.get("D"));
            }
        }

        private static final Set<String> SHAPE_TYPES=names("/Square /Circle /Line /Polygon /PolyLine");
        private static final Set<String> SHAPE_KEYS=names("Type Subtype Rect P C CA F AP Border IC");
        private void checkAppearance(Node annot) throws IOException {
            Node ap=annot.get("AP");
            require(ap.dict!=null && ap.dict.size()==1);
            Node stream=objects.get(ap.get("N").ref);
            require(stream!=null && stream.length>0 && stream.is("Subtype","/Form"));
            numbers(stream.get("BBox"),4);
            // guardResources checks every retained Form stream, including its image resources.
        }
        // Preserve only normal appearances with no alternate state, comments or active behavior.
        private void checkLinks(Node page, Node annots) throws IOException {
            if (annots.ref>0) annots=objects.get(annots.ref);
            require(annots!=null && annots.array!=null && annots.length<0);
            if (annots.array.isEmpty()) return;
            require(page.is("Type", "/Page"));
            for (Node ref : annots.array) {
                require(ref.ref > 0 && linkIds.add(ref.ref));
                Node link = objects.get(ref.ref);
                require(link != null && link.dict != null && link.length < 0);
                Map<String,Node> d = link.dict;
                if (d.containsKey("Type")) require(link.is("Type", "/Annot"));
                if (d.containsKey("P")) require(objects.get(link.get("P").ref) == page);
                numbers(link.get("Rect"),4);
                if(link.is("Subtype","/Widget")){
                    require(widgets.contains(ref.ref) && linkedWidgets.add(ref.ref));
                    continue;
                }
                if (MARKUP_TYPES.contains(link.get("Subtype").token)) {
                    require(MARKUP_KEYS.containsAll(d.keySet()));
                    if(d.containsKey("AP")) checkAppearance(link);
                    else require(!header.equals("%PDF-2.0"));
                    Node quads=link.get("QuadPoints");
                    require(quads.array!=null && !quads.array.isEmpty() && quads.array.size()%8==0);
                    numbers(quads,quads.array.size());
                    if(d.containsKey("C")) numbers(link.get("C"),3);
                    if(d.containsKey("CA")) require(directNumber(link.get("CA")));
                    if(d.containsKey("F")) scalar(link.get("F"));
                    continue;
                }
                if(SHAPE_TYPES.contains(link.get("Subtype").token)){
                    checkAppearance(link);
                    for(String key:d.keySet()){
                        if(SHAPE_KEYS.contains(key)) continue;
                        if(link.is("Subtype","/Line")) require("L".equals(key));
                        else require((link.is("Subtype","/Polygon") || link.is("Subtype","/PolyLine"))
                                && "Vertices".equals(key));
                    }
                    if(link.is("Subtype","/Line")) numbers(link.get("L"),4);
                    if(link.is("Subtype","/Polygon") || link.is("Subtype","/PolyLine")){
                        Node vertices=link.get("Vertices");
                        require(vertices.array!=null && vertices.array.size()>=6 && vertices.array.size()%2==0);
                        numbers(vertices,vertices.array.size());
                    }
                    if(d.containsKey("Border")) numbers(link.get("Border"),3);
                    for(String key:Arrays.asList("C","IC")) if(d.containsKey(key)) numbers(link.get(key),3);
                    if(d.containsKey("CA")) require(directNumber(link.get("CA")));
                    if(d.containsKey("F")) scalar(link.get("F"));
                    continue;
                }
                require(link.is("Subtype","/Link") && LINK_KEYS.containsAll(d.keySet()));
                if (d.containsKey("H")) require(link.is("H","/N") || link.is("H","/I")
                        || link.is("H","/O") || link.is("H","/P"));
                if (d.containsKey("Border")) numbers(link.get("Border"),3);
                localDestination(link);
            }
        }

        private final Set<Node> bookmarks = new HashSet<>();
        private static final Set<String> BOOKMARK_KEYS = names("Title Parent Next Prev First Last Dest A C F Count");

        private void readBookmarks(Node catalog) throws IOException {
            if (catalog.dict == null || !catalog.dict.containsKey("Outlines")) return;
            int id=catalog.get("Outlines").ref;
            Node outline=objects.get(id);
            require(outline!=null && outline.dict!=null && outline.length<0);
            int visible=bookmarkChildren(id,outline,0);
            if(outline.dict.containsKey("Count")) require(scalar(outline.get("Count"))==visible);
        }

        // Count only visible descendants. A closed branch has a negative Count
        // equal in magnitude to the number of children visible when opened.
        private int bookmarkChildren(int id,Node parent,int depth) throws IOException {
            require(depth<=24 && parent.dict.containsKey("First")==parent.dict.containsKey("Last"));
            if(!parent.dict.containsKey("First")) return 0;
            int current=parent.get("First").ref,prev=0,visible=0;
            do {
                checkCancelled();
                Node item=objects.get(current);
                require(item!=null && item.dict!=null && item.length<0 && bookmarks.add(item));
                require(BOOKMARK_KEYS.containsAll(item.dict.keySet()) && item.get("Parent").ref==id);
                require(string(item.get("Title")));
                if(prev==0) require(!item.dict.containsKey("Prev"));
                else require(item.get("Prev").ref==prev);
                if(item.dict.containsKey("C")) numbers(item.get("C"),3);
                if(item.dict.containsKey("F")) scalar(item.get("F"));
                if(item.dict.containsKey("A") || item.dict.containsKey("Dest")) localDestination(item);
                else require(item.dict.containsKey("First"));
                int children=bookmarkChildren(current,item,depth+1);
                visible++;
                if(children!=0 || item.dict.containsKey("Count")){
                    Node count=item.get("Count");
                    require(count.ref==0);
                    if(count.token.equals(Integer.toString(children))) visible+=children;
                    else require(children>0 && count.token.equals("-"+children));
                }
                prev=current;
                if(!item.dict.containsKey("Next")) break;
                current=item.get("Next").ref;
                require(current>0);
            } while(true);
            require(parent.get("Last").ref==prev);
            return visible;
        }

        // All referenced XObjects (including nested Forms) are already in live.
        // Work on distinct object IDs. Only rewrite direct, bounded DCT streams.
        int images, supported, tagged, skipped;
        private boolean inlineOrUnknown;
        private final Set<Integer> contentStreams = new HashSet<>();

        // A complete, direct 8-bit raw sample plane has no independent EXIF or XMP container.
        // Predictors must describe the same plane. Never retain trailing deflate data.
        private static final Set<String> PREDICTOR_KEYS=names("Predictor Colors Columns BitsPerComponent");
        private boolean rawSamples(Node n) throws IOException {
            if(n.length<=0 || !n.is("BitsPerComponent","8") ||
                    n.dict.containsKey("Mask") || n.dict.containsKey("Alternates") ||
                    n.dict.containsKey("ImageMask")) return false;
            if(n.dict.containsKey("SMask")){
                Node mask=objects.get(n.get("SMask").ref);
                if(mask==null || mask==n || !mask.is("Subtype","/Image") || !mask.is("ColorSpace","/DeviceGray")
                        || mask.dict.containsKey("SMask") || !mask.is("BitsPerComponent","8")
                        || scalar(mask.get("Width"))!=scalar(n.get("Width"))
                        || scalar(mask.get("Height"))!=scalar(n.get("Height"))) return false;
                // The normal resource pass must independently verify the mask stream.
            }
            int channels=n.is("ColorSpace","/DeviceGray")?1:n.is("ColorSpace","/DeviceRGB")?3:
                    n.is("ColorSpace","/DeviceCMYK")?4:0;
            if(channels==0 && n.dict.containsKey("ColorSpace")){
                Node space=n.get("ColorSpace");
                if(space.ref>0) space=objects.get(space.ref);
                if(space!=null && space.array!=null && space.array.size()==2 &&
                        "/ICCBased".equals(space.array.get(0).token) && profiles.contains(space.array.get(1).ref)){
                    Node profile=objects.get(space.array.get(1).ref);
                    if(profile!=null && profile.is("N","3")) channels=3;
                    else if(profile!=null && profile.is("N","4")) channels=4;
                }
            }
            if(channels==0) return false;
            int width=scalar(n.get("Width")),height=scalar(n.get("Height"));
            if(width<=0 || height<=0) return false;
            boolean rows=false;
            if(n.dict.containsKey("DecodeParms")){
                Node params=n.get("DecodeParms");
                if(params.dict==null || !PREDICTOR_KEYS.containsAll(params.dict.keySet())) return false;
                if(!params.dict.isEmpty()){
                    if(!n.is("Filter","/FlateDecode") || !params.dict.containsKey("Predictor")) return false;
                    int predictor=scalar(params.get("Predictor"));
                    if(predictor!=2 && (predictor<10 || predictor>15)) return false;
                    if((params.dict.containsKey("Colors")?scalar(params.get("Colors")):1)!=channels ||
                            (params.dict.containsKey("Columns")?scalar(params.get("Columns")):1)!=width ||
                            (params.dict.containsKey("BitsPerComponent") && !params.is("BitsPerComponent","8"))) return false;
                    rows=predictor>=10;
                }
            }
            long rowBytes=(long)width*channels+(rows?1:0);
            if(rowBytes>(1L<<30)/height) return false;
            long expected=rowBytes*height, nextFilter=0;
            if(!n.dict.containsKey("Filter")) return n.length==expected;
            if(!n.is("Filter","/FlateDecode")) return false;
            java.util.zip.Inflater decoder=new java.util.zip.Inflater();
            try{
                decoder.setInput(data,n.offset,n.length);
                byte[] block=new byte[16384];
                while(!decoder.finished()){
                    checkCancelled();
                    int count=decoder.inflate(block);
                    if(rows){
                        while(nextFilter<count){
                            if((block[(int)nextFilter]&255)>4) return false;
                            nextFilter+=rowBytes;
                        }
                        nextFilter-=count;
                    }
                    expected-=count;
                    if(expected<0 || (count==0 && !decoder.finished())) return false;
                }
                return expected==0 && decoder.getRemaining()==0;
            }catch(java.util.zip.DataFormatException e){throw new IOException(e);}
            finally{decoder.end();}
        }

        void resources(boolean rewrite) throws IOException {
            images = supported = tagged = skipped = 0;
            for (int id : live) {
                checkCancelled();
                Node n = objects.get(id);
                if (n.is("Subtype", "/Image")) {
                    images++;
                    if(rawSamples(n)){
                        supported++;
                        continue;
                    }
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
            // Allow only known display profiles with an exact stream boundary.
            if(profile.dict.containsKey("Filter") && !profile.is("Filter","/FlateDecode")){
                inlineOrUnknown=true;
                return;
            }
            try {
                java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
                if(!profile.dict.containsKey("Filter")){
                    hash.update(data,profile.offset,profile.length);
                }else{
                    java.util.zip.Inflater inflater=new java.util.zip.Inflater();
                    try{
                        inflater.setInput(data,profile.offset,profile.length);
                        byte[] buf=new byte[4096];
                        int size=0;
                        while(!inflater.finished()){
                            checkCancelled();
                            int k=inflater.inflate(buf);
                            size+=k;
                            if(size>4*1024*1024 || (k==0 && !inflater.finished())){inlineOrUnknown=true;return;}
                            hash.update(buf,0,k);
                        }
                        if(inflater.getRemaining()!=0){inlineOrUnknown=true;return;}
                    }catch(java.util.zip.DataFormatException invalid){inlineOrUnknown=true;return;}
                    finally{inflater.end();}
                }
                String fingerprint=new java.math.BigInteger(1,hash.digest()).toString(16);
                boolean rgb=profile.is("N","3") && Arrays.asList(
                        "eddaf344b5edea13269e0d20055f335610e5e0b6e33e6e536f2701bc18c5f7d5",
                        "e6028771e56fe0e12d53334fd12f22723fa6a82468d38d9e238fc0410f4062f7",
                        "ca7d91569a96add8475ee7f9bd55359cf94e3a11e62d22a053fe790cc28a92a1",
                        "d44d236faea0d436a07f2ef3e9bfe7f4c2182999a3d19acfc8e69150199cb64c"
                ).contains(fingerprint);
                boolean cmyk=profile.is("N","4") && "8472fa1493a024b800b67dee9424835ec0c41ab79490200ae8ec4a689fd1b9a9".equals(fingerprint);
                if(!rgb && !cmyk) inlineOrUnknown=true;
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
                require(w > 0 && h > 0 && (long)w * h <= heap/6);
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
            require(size > 1 && size <= objectLimit);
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
            properties(trailer);
            expect("startxref");
            require(number(token()) == start);
            endOfFile();
        }

        private final Set<Integer> propertyIds = new HashSet<>();

        private final Set<Integer> propertyPath=new HashSet<>();
        private int propertyNodes;
        // A custom property may be a bounded tree of indirect arrays and dictionaries.
        // Shared live nodes, cycles, streams, missing references and typed objects fail closed.
        private void checkProperty(Node prop,boolean custom,int depth) throws IOException {
            require(depth<=12 && ++propertyNodes<=8192);
            if(prop.ref!=0){
                int id=prop.ref;
                require(propertyPath.add(id));
                propertyIds.add(id);
                Node target=objects.get(id);
                require(target!=null && target.ref==0 && target.length<0);
                checkProperty(target,custom,depth+1);
                propertyPath.remove(id);
            } else if(prop.dict!=null || prop.array!=null){
                require(custom);
                if(prop.dict!=null) {
                    for(String key:prop.dict.keySet()){
                        require(!key.equals("Type") && !key.equals("Subtype") && !key.equals("Length"));
                        checkProperty(prop.get(key),true,depth+1);
                    }
                }else for(Node child:prop.array) checkProperty(child,true,depth+1);
            }else require(string(prop) || prop.token.startsWith("/") || "null".equals(prop.token)
                    || "true".equals(prop.token) || "false".equals(prop.token)
                    || NUMBER.matcher(prop.token).matches());
        }

        private void properties(Node trailer) throws IOException {
            require(scalar(trailer.get("Size")) == size);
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
                        checkProperty(props.get(name),!PROPERTIES.contains(name),0);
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
        }

        private void endOfFile() throws IOException {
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
                skip();
                if (at("0") && "0".equals(token()) && atReference()) {
                    n.ref = number(s);
                    require(n.ref > 0);
                } else pos = saved;
            } else {
                require(s.startsWith("/") || s.startsWith("(") || (s.startsWith("<") && s.endsWith(">"))
                    || s.equals("true") || s.equals("false") || s.equals("null") || NUMBER.matcher(s).matches());
            }
            return n;
        }

        private boolean atReference() throws IOException {
            skip();
            return at("R") && "R".equals(token());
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
            require(pos < data.length && ++tokens <= Math.min(heap/768,1500000));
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
                if (PROTECTED.contains(name)) {
                    MetadataCleaner.Unsupported refusal=new MetadataCleaner.Unsupported("PROTECTED");
                    refusal.signatureHint=!"Encrypt".equals(name);
                    throw refusal;
                }
                if(!indexed) require(!"XRefStm".equals(name) &&
                        !"XRef".equals(name) && !"ObjStm".equals(name));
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
