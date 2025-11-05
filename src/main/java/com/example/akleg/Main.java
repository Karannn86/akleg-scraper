package com.example.akleg;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.bonigarcia.wdm.WebDriverManager;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.io.File;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Main {

    public static class Member {
        public String Name = "";
        public String Title = "";
        public String Position = ""; // District
        public String Party = "";
        public String Address = "";
        public String Phone = "";
        public String Email = "";
        public String URL = "";
    }

    public static void main(String[] args) throws Exception {
        WebDriverManager.chromedriver().setup();
        ChromeOptions options = new ChromeOptions();
        options.addArguments("--disable-gpu");
        options.addArguments("--no-sandbox");
        options.addArguments("--disable-dev-shm-usage");
        options.addArguments("--remote-allow-origins=*");

        WebDriver driver = new ChromeDriver(options);
        WebDriverWait wait = new WebDriverWait(driver, Duration.ofSeconds(15));

        try {
            String baseUrl = "https://akleg.gov/senate.php";
            driver.get(baseUrl);

            List<WebElement> anchors = driver.findElements(By.cssSelector("a[href*='/basis/Member/Detail/']"));
            Set<String> hrefs = new LinkedHashSet<>();
            for (WebElement a : anchors) {
                String href = a.getAttribute("href");
                if (href != null && href.contains("/basis/Member/Detail/")) {
                    hrefs.add(href);
                }
            }

            System.out.println("Found " + hrefs.size() + " member links.");

            List<Member> members = new ArrayList<>();

            for (String href : hrefs) {
                try {
                    driver.get(href);
                    wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("body")));

                    String bodyText = driver.findElement(By.tagName("body")).getText();

                    String name = "";
                    try {
                        WebElement h1 = driver.findElement(By.xpath("//h1"));
                        String rawName = h1.getText().trim();
                        String[] nameParts = rawName.split("\\n");
                        if (nameParts.length > 1) {
                            name = nameParts[1].trim();
                        } else {
                            name = rawName;
                        }
                    } catch (Exception ex) {
                        System.err.println("Could not find Name for " + href);
                    }

                    String title = "Senator";

                    String position = "";
                    try {
                        Pattern posPattern = Pattern.compile("District:\\s*([A-Z])");
                        Matcher posMatcher = posPattern.matcher(bodyText);
                        if (posMatcher.find()) {
                            position = posMatcher.group(1).trim();
                        }
                    } catch (Exception e) {
                        System.err.println("Could not find Position using Regex for " + href);
                    }

                    String party = "";
                    try {
                        Pattern partyPattern = Pattern.compile("Party:\\s*(\\w+)");
                        Matcher partyMatcher = partyPattern.matcher(bodyText);
                        if (partyMatcher.find()) {
                            party = partyMatcher.group(1).trim();
                        }
                    } catch (Exception e) {
                        System.err.println("Could not find Party using Regex for " + href);
                    }

                    String email = "";
                    try {
                        WebElement mail = driver.findElement(By.xpath("//a[starts-with(@href,'mailto:')]"));
                        String hrefMail = mail.getAttribute("href");
                        email = hrefMail.substring("mailto:".length()).trim();
                    } catch (Exception ignored) {
                        System.err.println("Could not find Email for " + href);
                    }

                    String address = "";
                    String phone = "";
                    try {
                        int startPos = bodyText.indexOf("Session Contact");
                        String contactBlock = "";

                        if (startPos >= 0) {
                            String after = bodyText.substring(startPos);
                            int endPos = after.indexOf("Interim Contact");
                            if (endPos < 0) endPos = after.indexOf("Biography");
                            if (endPos < 0) endPos = Math.min(after.length(), 400);

                            contactBlock = after.substring(0, endPos);
                        } else {
                            startPos = bodyText.indexOf("Interim Contact");
                            if (startPos >= 0) {
                                String after = bodyText.substring(startPos);
                                int endPos = after.indexOf("Biography");
                                if (endPos < 0) endPos = Math.min(after.length(), 400);

                                contactBlock = after.substring(0, endPos);
                            }
                        }

                        if (!contactBlock.isEmpty()) {
                            String[] lines = contactBlock.split("\\n");
                            StringBuilder addrB = new StringBuilder();
                            for (String ln : lines) {
                                ln = ln.trim();
                                if (ln.startsWith("Phone:") && phone.isEmpty()) {
                                    phone = ln.replace("Phone:","").trim();
                                } else if (!ln.isEmpty() && !ln.contains("Contact") && !ln.startsWith("Toll-Free:") && !ln.startsWith("Email:") && !ln.startsWith("Fax:") && !ln.startsWith("Phone:")) {
                                    addrB.append(ln).append(", ");
                                }
                            }
                            address = addrB.toString().replaceAll(", $", "");
                        }
                    } catch (Exception ignored) {
                        System.err.println("Could not parse contact block for " + href);
                    }


                    Member m = new Member();
                    m.Name = name;
                    m.Title = title;
                    m.Position = position;
                    m.Party = party;
                    m.Address = address;
                    m.Phone = phone;
                    m.Email = email;
                    m.URL = href;

                    members.add(m);
                    System.out.println("Scraped: " + m.Name + " | " + m.Party + " | " + m.Position);

                    try { Thread.sleep(500); } catch (InterruptedException ignored) {}

                } catch (Exception e) {
                    System.err.println("Failed to scrape: " + href + " -> " + e.getMessage());
                }
            }

            ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
            File out = new File("senators_fixed.json");
            mapper.writeValue(out, members);
            System.out.println("Wrote " + members.size() + " members to " + out.getAbsolutePath());

        } finally {
            driver.quit();
        }
    }
}