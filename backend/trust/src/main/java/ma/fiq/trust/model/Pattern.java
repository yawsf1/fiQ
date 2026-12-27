package ma.fiq.trust.model;





/** Strangers of several banks paying the same account, and whether that account is new. */
public record Pattern(int payers, int banks, boolean fresh) {
    public static final int PAYERS = 3;
    public static final int BANKS = 3;
    public static final Pattern NONE = new Pattern(0, 0, false);

    public boolean unusual() {
        return fresh && payers >= PAYERS && banks >= BANKS;
    }
}
