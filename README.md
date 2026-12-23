# ReceiptEdit: Invoices, Receipts and Sales Tax

ReceiptEdit is a free receipt maker and invoice generator: make itemized receipts and invoices with tax and download PDF or PNG, no sign-up.

This plugin brings ReceiptEdit into IntelliJ IDEA, PyCharm, WebStorm, PhpStorm, GoLand, Rider, RubyMine, CLion, Android Studio and every other IntelliJ-based IDE (2024.1 or newer):

- **Sales tax by ZIP code.** The combined state and local rate for any US ZIP code, from the states' official rate files, with a breakdown by area. Free, no key.
- **Sales tax by state.** The state rate and the average combined rate for any of the 50 states. Free, no key.
- **Invoice and receipt totals.** Open an invoice or receipt JSON file and get the subtotal, discounts, each tax line and the total. Free, no key, no document is made.
- **Create a PDF from JSON.** Turn the JSON in the editor into an invoice or receipt PDF (or PNG, or an XML e-invoice) and save it to your project. Needs your free API key.
- **Sample JSON.** Insert a sample invoice or receipt to start from.
- **The website tools.** Open the free [receipt maker](https://receiptedit.com/receipt-maker) and [invoice generator](https://receiptedit.com/invoice-generator) in your browser.

## Install

In the IDE: **Settings | Plugins | Marketplace**, search for **ReceiptEdit**, click **Install**.

Or download the zip from the [JetBrains Marketplace](https://plugins.jetbrains.com) and use **Settings | Plugins | gear icon | Install Plugin from Disk**.

## Use it

Everything is under **Tools | ReceiptEdit** and in the editor's right-click menu.

| Action | What it does |
| --- | --- |
| Look Up Sales Tax by ZIP Code... | Combined US sales tax for a ZIP code, with **Copy rate** and **Show details** |
| Look Up Sales Tax by State... | State and average combined rate for a state name, slug or code (California, new-york, TX) |
| Calculate Totals from JSON | Subtotal, discount, taxes and total for the invoice or receipt JSON in the editor (or the selected part of it) |
| Create PDF from JSON... | Makes the invoice or receipt with your API key and saves it where you choose |
| Insert Sample Invoice JSON | A sample invoice in an empty JSON editor, or as a new scratch file |
| Insert Sample Receipt JSON | A sample receipt in an empty JSON editor, or as a new scratch file |
| Open Receipt Maker | Opens https://receiptedit.com/receipt-maker |
| Open Invoice Generator | Opens https://receiptedit.com/invoice-generator |
| Open API Docs | Opens https://receiptedit.com/developers |
| API Key Settings... | Opens Settings, Tools, ReceiptEdit |

A selected ZIP code in the editor is filled in for you.

### The JSON

The JSON is the body of the [ReceiptEdit API](https://receiptedit.com/developers). A small invoice:

```json
{
  "document_type": "invoice",
  "number": "INV-1001",
  "date": "2026-12-23",
  "seller": { "name": "Maple Lane Design Studio", "address": "120 Maple Lane\nPortland, OR 97205" },
  "buyer": { "name": "Harbor View Dental" },
  "items": [
    { "description": "Logo design", "quantity": 1, "unit_price": 450 },
    { "description": "Website updates", "quantity": 3, "unit": "hour", "unit_price": 85 }
  ],
  "tax_rate": 10.55,
  "tax_label": "Sales tax"
}
```

It becomes a **receipt** when `document_type` is `receipt`, `donation_receipt` or `rent_receipt`, when `layout` is `thermal` or `simple`, or when it uses receipt fields (`tip`, `payment_method`, `time`). Otherwise it is an **invoice** (also quotes, estimates, proforma invoices, credit notes, purchase orders and packing slips through `document_type`). Set `"format": "png"` for a PNG, `"language"` for one of 11 label languages, or `"einvoice": {"format": "xrechnung"}` for an EU e-invoice. Comments in the JSON are fine.

## API key

Sales tax lookups and totals need no key. To create documents, get a free key at [receiptedit.com/account/developer](https://receiptedit.com/account/developer) (300 documents a month) and paste it in **Settings | Tools | ReceiptEdit**. The key is kept in the IDE password safe (your system keychain or KeePass), never in settings files, and is sent only to receiptedit.com. Clear the field and click **Apply** to remove it.

Documents are for your own business. Business names that match a known brand are refused by the API.

## Privacy

The plugin sends nothing on its own. It calls receiptedit.com only when you run one of its actions, and it follows the IDE proxy settings. See the [privacy policy](https://receiptedit.com/privacy-policy) and [API terms](https://receiptedit.com/terms-and-conditions#api).

## Build from source

Needs JDK 21 (Gradle runs on it; the plugin targets Java 17 so it loads in 2024.1).

```
./gradlew buildPlugin                  # zip in build/distributions/
./gradlew test                         # unit tests with a local mock server, plus headless IDE tests
./gradlew verifyPluginConfiguration
./gradlew verifyPlugin                 # IntelliJ Plugin Verifier against 2024.1.7, 2025.3 and 2026.3.2
./gradlew test -Preceiptedit.live=true --tests '*LiveApiTest*'   # 4 calls to the free live endpoints
```

The live test calls only the free no-key endpoints (sales tax, totals, layouts) and never makes a document.

## About ReceiptEdit

ReceiptEdit is a free receipt maker and invoice generator: make itemized receipts and invoices with tax and download PDF or PNG, no sign-up. Try the [receipt maker](https://receiptedit.com/receipt-maker) and the [invoice generator](https://receiptedit.com/invoice-generator), browse 1,000+ [receipt templates](https://receiptedit.com/templates), or read the [developer docs](https://receiptedit.com/developers).

Also available: [ReceiptEdit for VS Code](https://github.com/receiptedit/receiptedit-vscode).

Questions: hello@receiptedit.com

## License

MIT, see [LICENSE](LICENSE).
