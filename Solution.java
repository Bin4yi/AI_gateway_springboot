import java.util.ArrayList;
import java.util.HashMap;

class Solution {
    public int[] intersect(int[] nums1, int[] nums2) {
        HashMap<Integer, Integer> countMap = new HashMap<>();

        // Step 1: Count every number in nums1
        HashSet<Integer> count1= new HashSet<>();
        for (int i=0; i<nums1.length; i++){
            int currentNum = nums1[i];
            if (!count1.contains(currentNum)){
                count1.put(currentNum);
            }
        }

        Set<Integer> matches = new HashSet<>();

        for (int i=0; i< nums2.length; i++){
            int currNum2= nums2[i];
            if (count1.contains[currNum2]){
                matches.add(currNum2);
            }
        }

        int[] result = new int[matches.size()];
        for (int i = 0; i < matches.size(); i++) {
            result[i] = matches.get(i);
        }

        return result;
    }
}