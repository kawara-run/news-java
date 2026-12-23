import com.google.genai.Client;
import com.google.genai.types.GenerateContentResponse;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public class TechNewspaper {

    static final List<String> FEEDS = List.of(
            "https://hnrss.org/frontpage",
            "https://zenn.dev/feed",
            "https://b.hatena.ne.jp/hotentry/it.rss",
            "https://gigazine.net/news/rss_2.0/"
    );

    public static void main(String[] args) throws Exception {
        HttpClient http = HttpClient.newHttpClient();
        List<String> items = new ArrayList<>();

        for (String url : FEEDS) {
            try {
                items.addAll(fetchItems(http, url, 10));
            } catch (Exception e) {
                System.err.println("取得失敗: " + url + " (" + e.getMessage() + ")");
            }
        }

        String prompt = """
                以下はIT関連の記事一覧です。新聞形式でまとめてください。
                - 一面トップ(最重要3件)
                - カテゴリ別(AI/開発/セキュリティ/ガジェット等)に各記事2行要約+URL
                - 最後に「編集後記」を一言
                出力は日本語のMarkdown本文のみ。見出しは「##」から始め、
                全体を```markdownなどのコードブロックで囲まないこと。
                記事のURLは [タイトル](URL) 形式のリンクにすること。

                %s
                """.formatted(String.join("\n", items));

        Client client = new Client(); // 環境変数 GEMINI_API_KEY を自動で読み込む
        GenerateContentResponse response =
                client.models.generateContent("gemini-3.8-flash", prompt, null);

        String body = stripCodeFence(response.text());
        String today = LocalDate.now(ZoneId.of("Asia/Tokyo")).toString();
        String markdown = "# IT技術新聞 " + today + "\n\n" + body + "\n";

        Path out = Path.of("output", "newspaper-" + today + ".md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, markdown, StandardCharsets.UTF_8);

        System.out.println("保存しました: " + out.toAbsolutePath());
    }

    /** モデルが全体を ```markdown ... ``` で囲んだ場合に外す */
    static String stripCodeFence(String s) {
        String t = s.trim();
        if (t.startsWith("```")) {
            int firstNewline = t.indexOf('\n');
            if (firstNewline > 0) t = t.substring(firstNewline + 1);
            if (t.endsWith("```")) t = t.substring(0, t.length() - 3);
        }
        return t.trim();
    }

    static List<String> fetchItems(HttpClient http, String url, int limit) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "TechNewspaperBot/1.0")
                .build();
        byte[] body = http.send(req, HttpResponse.BodyHandlers.ofByteArray()).body();

        Document doc = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(body));

        NodeList nodes = doc.getElementsByTagName("item");
        List<String> result = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, nodes.getLength()); i++) {
            Element item = (Element) nodes.item(i);
            String title = text(item, "title");
            String link = text(item, "link");
            String desc = text(item, "description").replaceAll("<[^>]+>", "");
            if (desc.length() > 300) desc = desc.substring(0, 300);
            result.add("- " + title + "\n  " + link + "\n  " + desc);
        }
        return result;
    }

    static String text(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        return list.getLength() == 0 ? "" : list.item(0).getTextContent().trim();
    }
}