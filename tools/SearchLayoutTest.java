package nova.visuals;

/** Menu input in English, Ukrainian and Russian keyboard layouts. Run with -ea. */
public final class SearchLayoutTest {
    private static void check(String input,String name) {
        var search=new MenuSearch();
        search.insert(input,1);
        assert search.query.equals(input) && search.caret==input.length();
        assert !search.results.isEmpty() && search.results.getFirst().name().equals(name) : input+" -> "+search.results;
        assert search.results.stream().filter(hit->hit.name().equals(name)).count()==1;
    }

    public static void main(String[] args) {
        check("ратві","Hands");
        check("ратвы","Hands");
        check("рфтві","Hands");
        check("рфтвы","Hands");
        check("РАТВІ","Hands");
        check("haтві","Hands");
        check("рат","Hands");
        check("руки","Hands");
        check("hands","Hands");
        check("ьувшф здфнук","Media Player");
        check("ызщешан","Media Player");
        check("плеєр","Media Player");
        check("ащп","Fog");
        System.out.println("PASS menu keyboard layouts");
    }
}
