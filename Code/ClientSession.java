public class ClientSession {
    public String heloHostname = null;
    public String mailFrom = null;
    public List<String> rcptTo = new ArrayList<>();
    public boolean collectingData = false;
    public StringBuilder messageBody = new StringBuilder();
}
