package net.accs.resourcepack.common;

import java.io.StringReader;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

public record PublishedPackManifest(String version, URI downloadUri, String sha1, String sha256, long bytes) {
    public static final long MAX_BYTES=256L*1024L*1024L;
    public PublishedPackManifest{version=ResourcePackConfig.validatePublishedVersion(version);if(downloadUri==null||downloadUri.getHost()==null||!allowed(downloadUri))throw new IllegalArgumentException("download-url must use HTTPS");sha1=hash(sha1,40,"sha1");sha256=hash(sha256,64,"sha256");if(bytes<1||bytes>MAX_BYTES)throw new IllegalArgumentException("invalid resource pack size");}
    public static CompletableFuture<PublishedPackManifest> fetch(HttpClient client,URI uri){if(uri==null||uri.getHost()==null||!allowed(uri))return CompletableFuture.failedFuture(new IllegalArgumentException("manifest URL must use HTTPS"));HttpRequest request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).header("Accept","text/plain").GET().build();return client.sendAsync(request,HttpResponse.BodyHandlers.ofString()).thenApply(response->{if(response.statusCode()!=200)throw new IllegalStateException("manifest HTTP "+response.statusCode());return parse(response.body());});}
    public static PublishedPackManifest parse(String body){try{Properties p=new Properties();p.load(new StringReader(body));return new PublishedPackManifest(p.getProperty("version"),URI.create(p.getProperty("download-url","")),p.getProperty("sha1"),p.getProperty("sha256"),Long.parseLong(p.getProperty("bytes","0")));}catch(Exception e){throw new IllegalArgumentException("invalid published resource pack manifest",e);}}
    private static boolean allowed(URI uri){if("https".equalsIgnoreCase(uri.getScheme()))return true;String host=uri.getHost();return "http".equalsIgnoreCase(uri.getScheme())&&("127.0.0.1".equals(host)||"localhost".equalsIgnoreCase(host));}
    private static String hash(String value,int length,String field){if(value==null||!value.matches("(?i)[0-9a-f]{"+length+"}"))throw new IllegalArgumentException("invalid "+field);return value.toLowerCase(java.util.Locale.ROOT);}
}
