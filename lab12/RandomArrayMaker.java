package lab12;

import java.util.Arrays;

public class RandomArrayMaker {

    // Makes an array of "size" random numbers, from 0 up to (but not including) maxNumber.
    public static int[] makeRandomArray(int size, int maxNumber) {
        int[] array = new int[size];
        for (int i = 0; i < size; i++) {
            array[i] = (int) (Math.random() * maxNumber);
        }
        return array;
    }

    // Same as makeRandomArray(), but the numbers are sorted.
    public static int[] makeRandomSortedArray(int size, int maxNumber) {
        int[] array = makeRandomArray(size, maxNumber);
        Arrays.sort(array);
        return array;
    }

    // Makes a 2D array with "size" rows and "size" columns of random numbers.
    public static int[][] makeRandom2DArray(int size, int maxNumber) {
        int[][] array = new int[size][size];
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                array[i][j] = (int) (Math.random() * maxNumber);
            }
        }
        return array;
    }
}
