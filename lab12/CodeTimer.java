package lab12;

import java.util.List;

public abstract class CodeTimer {

    // Times the code on each input size, running it "runs" times on each one.
    public void measureTimeOnAllSizes(List<Integer> inputSizes, int runs) {
        for (int inputSize : inputSizes) {
            double elapsedTime = measureTimeOnOneSize(inputSize, runs);
            System.out.println("input size: " + inputSize + ", elapsed time: " + elapsedTime
                    + " seconds (" + runs + " runs)");
        }
    }

    // Runs the code "runs" times on one input size, and returns how many seconds it took.
    public abstract double measureTimeOnOneSize(int inputSize, int runs);

}
