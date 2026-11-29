new Vue({
  el: '#operations',
  data: {
    shopId: Number(new URLSearchParams(location.search).get('shopId')) || '',
    shop: null, visitAt: '', partySize: 2, reservations: [], reservationsLoaded: false,
    shopReservations: false, reviews: [], rating: 5, reviewText: '', skills: [],
    modelConfigured: null, skill: '', material: '', draft: '', message: '', turns: [],
    sessionId: null, orders: [], ordersLoaded: false, notice: '', busy: {}
  },
  mounted() {
    if (this.shopId) this.loadShop();
    axios.get('/ai/skills').then(({data}) => {
      this.modelConfigured = data.configured;
      this.skills = data.skills;
      this.skill = data.skills.length ? data.skills[0].key : '';
    }).catch(this.showError);
  },
  methods: {
    showError(error) {
      this.notice = typeof error === 'string' ? error : '请求失败，请重试。';
    },
    async action(name, request) {
      if (this.busy[name]) return;
      this.$set(this.busy, name, true);
      this.notice = '';
      try {
        await request();
      } catch (error) {
        this.showError(error);
      } finally {
        this.$set(this.busy, name, false);
      }
    },
    time(value) { return new Date(value).toLocaleString('zh-CN', {hour12: false}); },
    orderStatus(status) {
      return {1: '未支付', 2: '已支付', 3: '已核销', 4: '已取消', 5: '退款中', 6: '已退款'}[status] || '处理中';
    },
    checkedShopId() {
      if (!Number.isSafeInteger(this.shopId) || this.shopId < 1) throw '请先填写有效的店铺 ID。';
      return this.shopId;
    },
    loadShop() {
      return this.action('shop', async () => {
        const id = this.checkedShopId();
        const [shop, reviews] = await Promise.all([
          axios.get('/shop/' + id), axios.get('/operations/shops/' + id + '/reviews')
        ]);
        this.shop = shop.data;
        this.reviews = reviews.data;
      });
    },
    loadReservations() {
      return this.action('reservations', async () => {
        this.reservations = (await axios.get('/operations/reservations')).data;
        this.reservationsLoaded = true;
        this.shopReservations = false;
      });
    },
    loadShopReservations() {
      return this.action('reservations', async () => {
        this.reservations = (await axios.get('/operations/shops/' + this.checkedShopId() + '/reservations')).data;
        this.reservationsLoaded = true;
        this.shopReservations = true;
      });
    },
    reserve() {
      return this.action('reserve', async () => {
        await axios.post('/operations/reservations', {
          shopId: this.checkedShopId(), visitAt: this.visitAt, partySize: this.partySize
        });
        await this.loadReservations();
        this.notice = '预约已提交。';
      });
    },
    cancel(id) {
      return this.action('cancel', async () => {
        await axios.delete('/operations/reservations/' + id);
        await this.loadReservations();
        this.notice = '预约已取消。';
      });
    },
    review() {
      return this.action('review', async () => {
        const id = this.checkedShopId();
        await axios.post('/operations/shops/' + id + '/reviews', {rating: this.rating, content: this.reviewText});
        this.reviewText = '';
        await this.loadShop();
        this.notice = '评价已保存。';
      });
    },
    generate() {
      return this.action('skill', async () => {
        this.draft = (await axios.post('/ai/skills/' + encodeURIComponent(this.skill),
          {shopId: this.checkedShopId(), input: this.material}, {timeout: 50000})).data;
      });
    },
    loadOrders() {
      return this.action('orders', async () => {
        this.orders = (await axios.get('/operations/orders')).data;
        this.ordersLoaded = true;
      });
    },
    send() {
      return this.action('chat', async () => {
        const question = this.message;
        const {data} = await axios.post('/ai/chat', {
          sessionId: this.sessionId, message: question, shopId: this.shopId || null
        }, {timeout: 80000});
        this.sessionId = data.sessionId;
        this.turns.push({role: 'user', content: question}, {role: 'assistant', content: data.answer});
        if (this.message === question) this.message = '';
      });
    },
    resetChat() { this.sessionId = null; this.turns = []; }
  }
});
