package dev.nextube.inspect;

import dev.nextube.core.ChannelTab;
import dev.nextube.core.InspectBuilder;
import dev.nextube.core.InspectResponse;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.core.YoutubeUrl;
import dev.nextube.core.YoutubeUrls;
import dev.nextube.ytdlp.YtDlpClient;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParser;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.stereotype.Service;

/** Resolves a pasted link into a preview without creating a job. */
@Service
public class InspectService {

    private final YtDlpClient ytDlp;
    private final int maxItems;
    private final JsonParser jsonParser = JsonParserFactory.getJsonParser();

    public InspectService(YtDlpClient ytDlp, @Value("${nextube.inspect.max-items:500}") int maxItems) {
        this.ytDlp = ytDlp;
        this.maxItems = maxItems;
    }

    public InspectResponse inspect(String rawUrl, boolean includeShorts, boolean includeLive) {
        return inspect(rawUrl, includeShorts, includeLive, null);
    }

    /** @param cookiesFile a private copy of the visitor's cookies for this call, or null */
    public InspectResponse inspect(String rawUrl, boolean includeShorts, boolean includeLive, Path cookiesFile) {
        YoutubeUrl url = YoutubeUrls.classify(rawUrl)
                .orElseThrow(() -> new NextubeException(ReasonCode.INVALID_URL));
        Set<String> archived = Set.of(); // there is no database, so nothing is marked "already downloaded" in the preview

        if (url.kind() == YoutubeUrl.Kind.VIDEO) {
            Map<String, Object> data = parse(ytDlp.dumpJson(url.url(), false, null, true, cookiesFile));
            return InspectBuilder.video(url, data, archived);
        }

        List<ChannelTab> tabs = url.kind() == YoutubeUrl.Kind.PLAYLIST
                ? List.of(new ChannelTab("videos", url.url()))
                : YoutubeUrls.channelTabUrls(url.url(), includeShorts, includeLive);
        InspectBuilder builder = new InspectBuilder(url, maxItems, archived);
        for (int i = 0; i < tabs.size(); i++) {
            ChannelTab tab = tabs.get(i);
            try {
                Map<String, Object> data = parse(ytDlp.dumpJson(tab.url(), true, maxItems + 1, false, cookiesFile));
                builder.addTab(tab.name(), data, i == 0);
            } catch (NextubeException e) {
                if (i == 0) {
                    throw e;
                }
                // optional tabs (shorts, streams) may simply not exist
            }
        }
        return builder.build();
    }

    private Map<String, Object> parse(String json) {
        try {
            return jsonParser.parseMap(json);
        } catch (RuntimeException e) {
            throw new NextubeException(ReasonCode.ERROR, e);
        }
    }
}
