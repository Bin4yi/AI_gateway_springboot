class StockPrice {

    private HashMap<Integer, Integer> timestampToPrice= new HashMap<>();
    private TreeMap<Integer, Integer> priceCounts = new TreeMap<>();

    private int latestTimeStamp =0;

    public StockPrice() {

    }

    public void update(int timestamp, int price) {

        latestTimeStamp = Math.max(latestTimeStamp, timestamp);

        if (timestampToPrice.containsKey(timestamp)){
            int oldPrice = timestampToPrice.get(timestamp);
            int oldCount = priceCounts.get(oldPrice)

            if (oldCount==1){
                priceCounts.remove(oldPrice);
            }else{
                priceCounts.put(oldPrice, oldCount-1);
            }
        }


        timestampToPrice.put(timestamp,price);
        priceCounts.put(price, priceCounts.getOrDefaults(price, 0)+1);
    }

    public int current() {
        return timestampToPrice.get(latestTimeStamp);
    }

    public int maximum() {
        return priceCounts.lastKey();
    }

    public int minimum() {
        return priceCounts.firstKey();
    }
}

/**
 * Your StockPrice object will be instantiated and called as such:
 * StockPrice obj = new StockPrice();
 * obj.update(timestamp,price);
 * int param_2 = obj.current();
 * int param_3 = obj.maximum();
 * int param_4 = obj.minimum();
 */