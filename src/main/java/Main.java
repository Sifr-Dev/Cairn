// Cairn prototype entry point (the hash-chain domain).
public class Main {
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--version")) {
            System.out.println("Cairn 0.1.0-proto");
        } else {
            System.out.println("Cairn: prototype ready");
        }
    }
}
