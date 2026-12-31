package myobjects.storage;

/** The requested operation cannot fit in a single page; the page is unchanged. */
public final class PageFullException extends IllegalStateException {
    public PageFullException() { super("Record does not fit in this page"); }
}
