import { expect, test, type Page } from "@playwright/test";

const day = process.env.E2E_DAY!;
const venue = process.env.E2E_VENUE!;
const slug = "music-box-mau-cau-giay";
const book = "/venues/" + slug + "/book?date=" + day;
const password = "matkhau123";

async function signIn(page: Page, user: string, next: string) {
  await page.goto("/login?next=" + encodeURIComponent(next));
  await page.locator('input[name="email"]').fill(user + "@example.com");
  await page.locator('input[name="password"]').fill(password);
  await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
  await expect(page).toHaveURL(next);
}

const submit = (page: Page) => page.getByRole("button", { name: "Đặt phòng ngay" });

test("register, find a venue by name and see the real booking grid", async ({ page }) => {
  await page.goto("/register");
  await page.locator('[name="displayName"]').fill("Khách E2E");
  await page.locator('input[name="email"]').fill("e2e@example.com");
  await page.locator('input[name="password"]').fill(password);
  await page.locator('input[name="confirmPassword"]').fill(password);
  await page.locator('form button[type="submit"]').click();
  await expect(page).toHaveURL("/");
  const search = page.getByRole("textbox", { name: "Tìm bằng câu tự nhiên" });
  await search.fill("Music Box Mẫu");
  await search.press("Enter");
  await expect(page.locator('a[href*="/venues/music-box-mau-cau-giay"]').first()).toBeVisible();
  await page.goto(book);
  await expect(page.getByRole("button", { name: /Phòng 1 14:00/ })).toBeEnabled();
});

test("two guests compete, owner confirms, customer cancels and the room reopens", async ({ page, browser, baseURL }) => {
  const other = await browser.newPage({ baseURL });
  const owner = await browser.newPage({ baseURL });
  const target = book + "&from=14:00";
  try {
    await signIn(page, "khach", target);
    await signIn(other, "admin", target);
    await other.locator('input[name="contactPhone"]:visible').fill("0912345678");
    for (const guest of [page, other]) {
      await expect(guest.getByRole("button", { name: /Phòng 1 14:00/ })).toHaveAttribute("aria-pressed", "true");
    }
    await submit(page).click();
    await expect(page.getByText(/Đã gửi yêu cầu đặt Phòng 1/).first()).toBeVisible();
    const conflict = other.waitForResponse((r) => r.url().endsWith("/api/bookings") && r.status() === 409);
    await submit(other).click();
    await conflict;
    await expect(other.getByText(/vừa có người đặt/).first()).toBeVisible();
    await signIn(owner, "chuquan", "/owner/venues/" + venue + "/schedule?date=" + day);
    await owner.getByRole("button", { name: "Phòng 1 · 14:00", exact: true }).click();
    const confirming = owner.waitForResponse((r) => r.url().endsWith("/confirm") && r.request().method() === "POST");
    await owner.getByRole("button", { name: "Xác nhận", exact: true }).click();
    expect((await confirming).status()).toBe(200);
    await page.goto("/booking");
    const order = page.getByRole("article").filter({ hasText: "14:00" });
    await expect(order.getByText("Đã xác nhận", { exact: true })).toBeVisible();
    await order.getByRole("button", { name: "Hủy đơn", exact: true }).click();
    const cancelling = page.waitForResponse((r) => r.url().endsWith("/cancel") && r.request().method() === "POST");
    await page.getByRole("alertdialog").getByRole("button", { name: "Hủy đơn" }).click();
    expect((await cancelling).status()).toBe(200);
    await expect(order).toHaveCount(0);
    await page.goto(book);
    await expect(page.getByRole("button", { name: /Phòng 1 14:00/ })).toBeEnabled();
  } finally {
    await other.close();
    await owner.close();
  }
});

test("time filter excludes a held family room and can switch to opening hours only", async ({ page }) => {
  const query = "/?people=5&date=" + day + "&from=16:00&to=17:00";
  const demo = page.locator('a[href*="/venues/music-box-mau-cau-giay"]').first();
  await signIn(page, "khach", query);
  await expect(demo).toBeVisible();
  await page.goto(book);
  await page.getByRole("button", { name: /Phòng 3 16:00/ }).click();
  await page.getByRole("button", { name: /Phòng 3 16:30/ }).click();
  await submit(page).click();
  await expect(page.getByText(/Đã gửi yêu cầu đặt Phòng 3/).first()).toBeVisible();
  await page.goto(query);
  await expect(page.getByText("Không có quán nào khớp bộ lọc")).toBeVisible();
  await expect(demo).toHaveCount(0);
  await page.getByRole("button", { name: /^Bộ lọc/ }).click();
  await page.locator("#f-available").click();
  await page.getByRole("dialog").getByRole("button", { name: /Hiện .*quán|Xem kết quả/ }).click();
  await expect(page).toHaveURL(/availableOnly=false/);
  await expect(demo).toBeVisible();
});

test("admin reviews the low confidence preview before publishing", async ({ page }) => {
  await signIn(page, "admin", "/admin/proposals");
  await page.getByRole("button", { name: /Duyệt tất cả \(1\)/ }).click();
  await expect(page.getByText(/1 đề xuất có độ tin cậy dưới 85%/)).toBeVisible();
  await page.getByRole("button", { name: "Vẫn duyệt tất cả" }).click();
  await expect(page.getByText("Không còn đề xuất nào chờ duyệt.")).toBeVisible();
});

test("extending a room across the 18:00 price change keeps the original charge", async ({ page, browser, baseURL }) => {
  await signIn(page, "khach", book);
  await page.getByRole("button", { name: /Phòng 2 17:00/ }).click();
  await page.getByRole("button", { name: /Phòng 2 17:30/ }).click();
  const booking = page.waitForResponse((r) => r.url().endsWith("/api/bookings") && r.request().method() === "POST");
  await submit(page).click();
  const [original] = await (await booking).json();
  const weekday = new Date(day + "T12:00:00Z").getUTCDay();
  const daytime = weekday >= 1 && weekday <= 4 ? 30000 : 40000;
  expect(original.priceTotal).toBe(daytime);
  const owner = await browser.newPage({ baseURL });
  try {
    await signIn(owner, "chuquan", "/owner/venues/" + venue + "/schedule?date=" + day);
    await owner.getByRole("button", { name: "Phòng 2 · 17:00", exact: true }).click();
    const response = owner.waitForResponse((r) => r.url().endsWith("/bookings/" + original.id + "/extend"));
    await owner.getByRole("button", { name: "Gia hạn", exact: true }).click();
    const extended = await (await response).json();
    expect(extended.priceDetail[0]).toEqual(original.priceDetail[0]);
    expect(extended.priceDetail[1]).toMatchObject({ from: "18:00", to: "19:00", amount: daytime + 20000 });
    expect(extended.priceTotal).toBe(daytime + daytime + 20000);
    await expect(owner.getByText("Đã gia hạn thêm 60 phút.").first()).toBeVisible();
  } finally {
    await owner.close();
  }
});
