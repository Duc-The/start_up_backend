package ocop.vn.ocop_tourims_platform.service.dataset;

/** A cell value that cannot be read. The message is shown to the Admin next to the cell. */
public class DatasetValueException extends IllegalArgumentException {
  public DatasetValueException(String message) {
    super(message);
  }
}
