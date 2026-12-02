package lab12;

public class BinarySearch {

    // Returns whether needle is in haystack. Assumes haystack is sorted.
    public static boolean binaryContains(int[] haystack, int needle) {
        return containsBetween(haystack, needle, 0, haystack.length - 1);
    }

    // Looks for needle between index low and index high (inclusive).
    public static boolean containsBetween(int[] haystack, int needle, int low, int high) {
        if (low > high) {
            return false;
        }
        int mid = (low + high) / 2;
        if (needle < haystack[mid]) {
            return containsBetween(haystack, needle, low, mid - 1);
        }
        if (needle > haystack[mid]) {
            return containsBetween(haystack, needle, mid + 1, high);
        }
        return true;
    }
}
