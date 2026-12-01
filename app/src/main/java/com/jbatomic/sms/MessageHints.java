package com.jbatomic.sms;
import java.util.Locale;
import java.util.regex.*;
final class MessageHints {
    private static final Pattern CODE=Pattern.compile("(?i)(?:code(?: de (?:connexion|vérification|validation|sécurité|confirmation|activation))?|otp|verification code|one.time code)\\s*(?:est|is|:|=|[-–])?\\s*[:=]?\\s*([0-9]{4,8})(?![0-9])");
    static String code(String body){if(body==null)return null;Matcher m=CODE.matcher(body);return m.find()?m.group(1):null;}
    static boolean suspicious(String body){if(body==null)return false;String b=body.toLowerCase(Locale.ROOT);boolean link=b.contains("http://")||b.contains("https://")||b.contains("bit.ly/")||b.contains("tinyurl.com/");return link&&(b.contains("compte suspendu")||b.contains("compte bloqué")||b.contains("frais de livraison")||b.contains("paiement obligatoire")||b.contains("carte vitale expir")||b.contains("amende impayée")||b.contains("verify your account")||b.contains("account suspended"));}
    static String category(String body){if(suspicious(body))return "spam";if(code(body)!=null)return "code";String b=body==null?"":body.toLowerCase(Locale.ROOT);if(b.contains("colis")||b.contains("livraison")||b.contains("tracking"))return "delivery";if(b.contains("virement")||b.contains("carte bancaire")||b.contains("prélèvement"))return "bank";if(b.contains("promotion")||b.contains("code promo")||b.contains("soldes"))return "promo";return "all";}
}