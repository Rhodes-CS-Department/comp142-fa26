package lab12;

public class BinarySearchTimer extends CodeTimer {

    public double measureTimeOnOneSize(int inputSize, int runs) {
        // Make a sorted array of "inputSize" random numbers from 0 to 10,000.
        int[] randomNums = RandomArrayMaker.makeRandomSortedArray(inputSize, 10000);

        Stopwatch watch = new Stopwatch();
        watch.start();

        for (int run = 0; run < runs; run++) {
            // The array only has numbers from 0 to 9,999, so this search never finds
            // what it's looking for: the worst case.
            int needle = 10000 + run % 10000;
            BinarySearch.binaryContains(randomNums, needle);
        }

        watch.stop();
        return watch.getElapsedTimeInSeconds();
    }
}
