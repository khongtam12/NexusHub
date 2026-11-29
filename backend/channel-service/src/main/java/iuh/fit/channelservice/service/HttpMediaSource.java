package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.HttpDownloader;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.exception.MediaTransferException;

import java.net.URI;
import java.util.List;
import java.util.Locale;

public class HttpMediaSource implements MediaSource {

    private final HttpDownloader downloader;
    private final String url;
    private final List<String> allowedHostSuffixes;

    public HttpMediaSource(HttpDownloader downloader, String url, List<String> allowedHostSuffixes) {
        this.downloader = downloader;
        this.url = url;
        this.allowedHostSuffixes = allowedHostSuffixes != null ? allowedHostSuffixes : List.of();
    }

    @Override
    public MediaContent open(long maxBytes) {
        return downloader.download(requireAllowedUri(), maxBytes);
    }

    private URI requireAllowedUri() {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new MediaTransferException("Media URL is invalid", 400);
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !isAllowedHost(uri.getHost(), allowedHostSuffixes)) {
            throw new MediaTransferException("Media URL is not an allowed HTTPS host: " + uri.getScheme() + "://"
                    + uri.getHost(), 400);
        }
        return uri;
    }

    public static boolean isAllowedHost(String host, List<String> allowedHostSuffixes) {
        if (host == null || host.isBlank() || allowedHostSuffixes == null) {
            return false;
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        for (String suffix : allowedHostSuffixes) {
            if (suffix == null || suffix.isBlank()) {
                continue;
            }
            String domain = suffix.trim().toLowerCase(Locale.ROOT);
            while (domain.startsWith(".")) {
                domain = domain.substring(1);
            }
            if (!domain.isEmpty() && (normalizedHost.equals(domain) || normalizedHost.endsWith("." + domain))) {
                return true;
            }
        }
        return false;
    }
}
