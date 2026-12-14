package ocop.vn.ocop_tourims_platform.service.dataset;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Matches files of the MEDIA folder to dataset records. A file sits at {@code
 * MEDIA/<Mã>/<vai trò>/<tên file>}: the code names a POI, product, product type or event, and the
 * role says where the file is shown.
 */
public final class DatasetMedia {
  public static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
  public static final long MAX_VIDEO_BYTES = 200L * 1024 * 1024;
  public static final int MAX_FILES = 3000;

  private static final Set<String> IMAGES = Set.of("jpg", "jpeg", "png", "webp", "avif", "gif");
  private static final Set<String> VIDEOS = Set.of("mp4", "mov", "webm");
  private static final Set<String> SYSTEM_FILES = Set.of(".ds_store", "thumbs.db", "desktop.ini");

  /** Roles per kind, in display order: the first image of the first role is the cover. */
  public static final Map<DatasetPlan.Kind, List<String>> ROLES =
      Map.of(
          DatasetPlan.Kind.POI,
          concat(
              List.of("cover", "gallery", "video", "logo", "founder", "tour", "process", "business", "cert"),
              numbered("step")),
          DatasetPlan.Kind.PRODUCT,
          List.of("cover", "gallery", "cert"),
          DatasetPlan.Kind.PRODUCT_TYPE,
          concat(List.of("thumbnail", "banner", "gallery", "process"), numbered("stage")),
          DatasetPlan.Kind.EVENT,
          List.of("banner", "cover", "gallery"));

  /** Roles of a POI that belong to its story rather than to the place itself. */
  public static final Set<String> STORY_ROLES =
      new LinkedHashSet<>(
          concat(List.of("logo", "founder", "tour", "process", "business"), numbered("step")));

  private static final Set<String> VIDEO_ROLES = Set.of("video", "gallery", "process", "tour");

  private DatasetMedia() {}

  /**
   * A declared file. problem is empty when the file can be uploaded; otherwise it says why the
   * file is left out.
   */
  public record Entry(
      String path,
      String code,
      String role,
      String fileName,
      DatasetPlan.Kind kind,
      String resourceType,
      long bytes,
      String sha256,
      String problem) {}

  public static Entry classify(String path, long bytes, String sha256, Map<String, DatasetPlan.Kind> codes) {
    String clean = path == null ? "" : path.replace('\\', '/').strip();
    List<String> parts = Arrays.stream(clean.split("/")).filter(p -> !p.isBlank()).toList();
    String file = parts.isEmpty() ? "" : parts.getLast();
    if (SYSTEM_FILES.contains(file.toLowerCase(Locale.ROOT)) || file.startsWith("."))
      return problem(clean, "", "", file, null, bytes, sha256, "Bỏ qua file hệ thống");
    if (parts.size() < 3)
      return problem(clean, "", "", file, null, bytes, sha256,
          "Sai vị trí: file phải nằm trong MEDIA/<Mã>/<vai trò>/");
    String code = parts.get(parts.size() - 3).strip().toUpperCase(Locale.ROOT);
    String role = parts.get(parts.size() - 2).strip().toLowerCase(Locale.ROOT);
    if (sha256 == null || !sha256.matches("[0-9a-f]{64}"))
      return problem(clean, code, role, file, null, bytes, sha256, "Thiếu mã SHA-256 hợp lệ của file");
    DatasetPlan.Kind kind = codes.get(code);
    if (kind == null)
      return problem(clean, code, role, file, null, bytes, sha256,
          "Mã " + code + " không có trong đợt nhập này hoặc trong hệ thống");
    if (!ROLES.get(kind).contains(role))
      return problem(clean, code, role, file, kind, bytes, sha256,
          "Vai trò \"" + role + "\" không dùng cho " + kindName(kind) + ". Dùng: "
              + String.join(", ", ROLES.get(kind)));
    String extension = file.contains(".") ? file.substring(file.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
    String type = IMAGES.contains(extension) ? "image" : VIDEOS.contains(extension) ? "video" : "";
    if (type.isEmpty())
      return problem(clean, code, role, file, kind, bytes, sha256,
          "Định dạng không hỗ trợ. Ảnh: jpg, png, webp, avif, gif; video: mp4, mov, webm");
    if (type.equals("video") && (kind == DatasetPlan.Kind.PRODUCT || !VIDEO_ROLES.contains(role)))
      return problem(clean, code, role, file, kind, bytes, sha256,
          "Vai trò \"" + role + "\" chỉ nhận ảnh");
    if (type.equals("image") && role.equals("video"))
      return problem(clean, code, role, file, kind, bytes, sha256, "Thư mục video chỉ nhận video");
    long limit = type.equals("image") ? MAX_IMAGE_BYTES : MAX_VIDEO_BYTES;
    if (bytes <= 0 || bytes > limit)
      return new Entry(clean, code, role, file, kind, type, bytes, sha256,
          (type.equals("image") ? "Ảnh" : "Video") + " phải nhỏ hơn " + (limit / 1024 / 1024)
              + " MB");
    return new Entry(clean, code, role, file, kind, type, bytes, sha256, "");
  }

  /** Sort key inside one target: role order, then file name. */
  public static int roleOrder(DatasetPlan.Kind kind, String role) {
    return ROLES.get(kind).indexOf(role);
  }

  private static Entry problem(String path, String code, String role, String file,
      DatasetPlan.Kind kind, long bytes, String sha256, String problem) {
    return new Entry(path, code, role, file, kind, "", bytes, sha256 == null ? "" : sha256, problem);
  }

  public static String kindName(DatasetPlan.Kind kind) {
    return switch (kind) {
      case POI -> "POI";
      case PRODUCT -> "sản phẩm";
      case PRODUCT_TYPE -> "loại sản phẩm";
      case EVENT -> "sự kiện";
    };
  }

  private static List<String> numbered(String prefix) {
    return IntStream.rangeClosed(1, 5).mapToObj(i -> prefix + "-" + i).toList();
  }

  private static List<String> concat(List<String> a, List<String> b) {
    return Stream.concat(a.stream(), b.stream()).toList();
  }

  /** Files that would be uploaded twice (same content): only the first keeps its place. */
  public static List<Entry> dedupe(List<Entry> entries) {
    Set<String> seen = new LinkedHashSet<>();
    List<Entry> result = new ArrayList<>();
    for (Entry e : entries) {
      if (e.problem().isEmpty() && !seen.add(e.code() + "|" + e.sha256()))
        e = new Entry(e.path(), e.code(), e.role(), e.fileName(), e.kind(), e.resourceType(),
            e.bytes(), e.sha256(), "Trùng nội dung với một file khác của cùng mã, bỏ qua");
      result.add(e);
    }
    return result;
  }
}
