import org.json.JSONArray;
import org.json.JSONObject;
import org.koitharu.kotatsu.parsers.modules.api.SourceDescriptor;
import org.koitharu.kotatsu.parsers.modules.impl.NativeSourceModuleV2;

/**
 * Build-only catalogue extraction. Runs the real module entry point on the JVM
 * (no sites are contacted) and prints the catalogue as JSON, which the bundler
 * embeds into the signed manifest. The host re-runs catalogue() on the device
 * and requires an exact match with the manifest.
 */
public final class CatalogueMain {
	public static void main(String[] args) {
		JSONArray catalogue = new JSONArray();
		for (SourceDescriptor item : new NativeSourceModuleV2().catalogue()) {
			catalogue.put(new JSONObject()
				.put("id", item.getId())
				.put("title", item.getTitle())
				.put("locale", item.getLocale())
				.put("contentType", item.getContentType().name())
				.put("domains", new JSONArray(item.getDomains()))
				.put("isBroken", item.isBroken())
				.put("isTextNovel", item.isTextNovel())
				.put("audience", item.getAudience().name()));
		}
		System.out.println(catalogue);
	}
}
