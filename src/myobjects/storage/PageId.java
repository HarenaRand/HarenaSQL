package myobjects.storage;

/** Physical page address. Page zero is reserved for the table file header. */
public final class PageId {
    private final int fileId;
    private final int pageNumber;

    public PageId(int fileId, int pageNumber) {
        if (fileId < 0 || pageNumber < 0) throw new IllegalArgumentException("Negative page address");
        this.fileId = fileId;
        this.pageNumber = pageNumber;
    }

    public int getFileId() { return fileId; }
    public int getPageNumber() { return pageNumber; }

    @Override public boolean equals(Object other) {
        if (!(other instanceof PageId)) return false;
        PageId id = (PageId) other;
        return fileId == id.fileId && pageNumber == id.pageNumber;
    }

    @Override public int hashCode() { return 31 * fileId + pageNumber; }
    @Override public String toString() { return fileId + ":" + pageNumber; }
}
