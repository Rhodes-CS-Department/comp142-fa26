package lab12;

public class ArraySumTimer extends CodeTimer {

    public double measureTimeOnOneSize(int inputSize, int runs) {
        // Make an array of "inputSize" random numbers from 0 to 10,000.
        int[] randomNums = RandomArrayMaker.makeRandomArray(inputSize, 10000);

        // Make a stopwatch and start it.
        Stopwatch watch = new Stopwatch();
        watch.start();

        // Computers are fast, so we run the code many times to get a time big enough to measure.
        for (int run = 0; run < runs; run++) {

            // The code we're timing: add up the numbers in the array.
            int sum = 0;
            for (int i = 0; i < randomNums.length; i++) {
                sum += randomNums[i];
            }

        }

        // Stop the watch and return the elapsed time.
        watch.stop();
        return watch.getElapsedTimeInSeconds();
    }
}
